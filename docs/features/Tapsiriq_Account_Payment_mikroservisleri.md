# Tapşırıq: Account və Payment mikroservisləri

Nov 30, 2026 · @Ruslan

## Məqsəd

İki müstəqil Spring Boot mikroservisi yazın: **account-ms** və **payment-ms**. payment-ms ödəniş yaratmazdan əvvəl account-ms-ə OpenFeign ilə müraciət edir. account-ms Spring Security və JWT ilə qorunur, ona görə payment-ms istifadəçinin token-ini Feign interceptor vasitəsilə ötürməlidir.

Tapşırığı bitirəndə bu mövzuları praktikada tətbiq etmiş olacaqsınız:

- Database per service: hər servisin öz PostgreSQL bazası

- Servislər arası sinxron əlaqə: OpenFeign

- Xətaların ötürülməsi: Feign ErrorDecoder

- Token relay: Feign RequestInterceptor

- Spring Security + JWT ilə autentifikasiya və avtorizasiya

- Hər servisin ayrıca Docker Compose ilə qaldırılması

## Arxitektura

![ödəniş yaratma axını · 2 servis, 2 DB](arxitektura.png)

ödəniş yaratma axını · 2 servis, 2 DB

Client JWT ilə payment-ms-ə müraciət edir. RequestInterceptor token-i Feign sorğusuna qoyur, account-ms-in Security filter-i onu yoxlayır. account-ms-in xəta cavabları payment-ms-də ErrorDecoder vasitəsilə exception-lara çevrilir. Rənglənmiş üç hissə tapşırığın əsas fokusudur.

## 1. account-ms

account-ms istifadəçiləri və onların bank hesablarını saxlayır. Port **8081**-dir, bazası PostgreSQL-dəki accountdb-dir.

### Cədvəllər

**users**

| Sütun      | Tip          | Qayda                                        |
|------------|--------------|----------------------------------------------|
| id         | bigint       | PK, identity                                 |
| first_name | varchar(50)  | not null                                     |
| last_name  | varchar(50)  | not null                                     |
| email      | varchar(100) | not null, unique, login üçün istifadə olunur |
| password   | varchar(100) | not null, BCrypt hash                        |
| role       | varchar(20)  | USER və ya ADMIN                             |
| created_at | timestamp    | not null                                     |

**accounts**

| Sütun          | Tip           | Qayda                                                    |
|----------------|---------------|----------------------------------------------------------|
| id             | bigint        | PK, identity                                             |
| account_number | varchar(20)   | not null, unique, avtomatik yaranır (məs. AZ + 16 rəqəm) |
| currency       | varchar(3)    | AZN, USD, EUR                                            |
| balance        | numeric(19,2) | not null, default 0                                      |
| status         | varchar(20)   | ACTIVE, BLOCKED, CLOSED                                  |
| user_id        | bigint        | FK → users.id                                            |
| created_at     | timestamp     | not null                                                 |

### Endpoint-lər

| Metod | URL                                     | Kim çağıra bilər | Təsvir                                      |
|-------|-----------------------------------------|------------------|---------------------------------------------|
| POST  | /api/auth/register                      | hamı             | Qeydiyyat, rol avtomatik USER olur          |
| POST  | /api/auth/login                         | hamı             | Email + şifrə, cavabda JWT                  |
| GET   | /api/users/me                           | USER, ADMIN      | Token sahibinin məlumatı                    |
| GET   | /api/users                              | ADMIN            | Bütün istifadəçilər                         |
| POST  | /api/accounts                           | USER, ADMIN      | Token sahibinə yeni hesab açır              |
| GET   | /api/accounts/my                        | USER, ADMIN      | Token sahibinin hesabları                   |
| GET   | /api/accounts/by-number/{accountNumber} | USER, ADMIN      | Nömrəyə görə hesab, payment-ms bunu çağırır |

Cavablarda heç vaxt password sahəsi qaytarılmamalıdır. Entity birbaşa qaytarılmır, DTO (record) istifadə olunur.

## 2. account-ms: Security

account-ms stateless JWT autentifikasiyası ilə qorunur. Token yalnız /api/auth/\*\* endpoint-ləri və Swagger üçün tələb olunmur. Qalan bütün sorğular Authorization: Bearer \<token\> başlığı olmadan **401** qaytarmalıdır.

1.  SecurityFilterChain bean-i yazın. CSRF söndürülür, session STATELESS olur.

2.  Açıq yollar bunlardır: /api/auth/\*\*, /swagger-ui/\*\*, /swagger-ui.html, /v3/api-docs/\*\*.

3.  PasswordEncoder olaraq BCryptPasswordEncoder istifadə edin. Şifrə bazada açıq mətnlə saxlanılmamalıdır.

4.  JwtService yazın. O, token yaratmalı və yoxlamalıdır.

    - Kitabxana: io.jsonwebtoken:jjwt (və ya Spring-in oauth2-resource-server modulu).

    - Token-in sub sahəsi email olur. Əlavə claim-lər: userId, role.

    - Müddət 1 saatdır. Secret application.yml-dan oxunur, kodda yazılmır.

5.  JwtAuthenticationFilter (OncePerRequestFilter) yazın. O, header-dən token-i oxuyur, yoxlayır və SecurityContext-ə qoyur.

6.  Rol əsaslı icazə qurun. GET /api/users yalnız ADMIN üçündür: @PreAuthorize və ya requestMatchers istifadə edin.

7.  Swagger-də **Authorize** düyməsi işləməlidir. Bunun üçün bearerAuth security scheme əlavə edin.

8.  Security xətaları da JSON formatda qayıtmalıdır: token yoxdursa və ya səhvdirsə **401**, icazə yoxdursa **403**. Bunun üçün AuthenticationEntryPoint və AccessDeniedHandler yazın.

**Login cavabı nümunəsi:**

```json
{ "accessToken": "eyJhbGciOiJIUzI1NiJ9...", "tokenType": "Bearer", "expiresIn": 3600 }
```

## 3. payment-ms

payment-ms ödənişləri saxlayır. Port **8082**-dir, bazası ayrıca PostgreSQL-dəki paymentdb-dir. account-ms-in bazasına birbaşa qoşulmaq qadağandır: hesab məlumatı yalnız Feign ilə alınır.

### Cədvəl: payments

| Sütun          | Tip           | Qayda                                                                             |
|----------------|---------------|-----------------------------------------------------------------------------------|
| id             | bigint        | PK, identity                                                                      |
| account_id     | bigint        | not null, index. account-ms-dən gələn id-dir, JPA əlaqəsi (@ManyToOne) **yoxdur** |
| account_number | varchar(20)   | not null                                                                          |
| amount         | numeric(19,2) | not null, 0-dan böyük                                                             |
| currency       | varchar(3)    | not null                                                                          |
| description    | varchar(255)  | boş ola bilər                                                                     |
| status         | varchar(20)   | PENDING, COMPLETED, FAILED                                                        |
| created_at     | timestamp     | not null                                                                          |

### Endpoint-lər

| Metod | URL                             | Təsvir                                                     |
|-------|---------------------------------|------------------------------------------------------------|
| POST  | /api/payments                   | Ödəniş yarat: accountNumber, amount, currency, description |
| GET   | /api/payments/{id}              | Bir ödəniş                                                 |
| GET   | /api/payments?accountNumber=... | Hesabın ödənişləri                                         |

### Ödəniş yaratma qaydaları

1.  Client sorğunu Authorization: Bearer \<token\> ilə göndərir.

2.  payment-ms Feign ilə GET /api/accounts/by-number/{accountNumber} çağırır. Token interceptor tərəfindən ötürülür.

3.  Hesab ACTIVE deyilsə, cavab **400** olur.

4.  Hesabın valyutası sorğudakı valyutaya uyğun gəlmirsə, cavab **400** olur.

5.  Yoxlamalar keçərsə, ödəniş COMPLETED statusu ilə yazılır. Cavab **201** olur.

## 4. Feign: client, ErrorDecoder, RequestInterceptor

Tapşırığın əsas hissəsi budur. Üç hissə yazılmalıdır və üçü də yalnız AccountClient-ə aid olmalıdır. Konfiqurasiya klasına @Configuration qoyulmur ki, başqa Feign client-lərə avtomatik tətbiq olunmasın.

### 4.1 AccountClient

- @EnableFeignClients əlavə edin. Aslılıq: spring-cloud-starter-openfeign, versiyası Spring Cloud BOM ilə idarə olunur.

- account-ms-in URL-i application.yml-dan oxunur, kodda yazılmır: account-service.url.

- Connect və read timeout 3 saniyə olur, YAML-da təyin edilir.

```java
@FeignClient(name = "account-ms", url = "${account-service.url}",
             configuration = AccountClientConfig.class)
public interface AccountClient {
    @GetMapping("/api/accounts/by-number/{accountNumber}")
    AccountDto getByAccountNumber(@PathVariable("accountNumber") String accountNumber);
}
```

### 4.2 ErrorDecoder

account-ms-in HTTP xətaları payment-ms-in öz exception-larına çevrilir. GlobalExceptionHandler onları aşağıdakı statusla qaytarır.

| account-ms cavabı                 | payment-ms exception               | payment-ms cavabı             |
|-----------------------------------|------------------------------------|-------------------------------|
| 404                               | AccountNotFoundException           | 404, "Hesab tapılmadı: AZ..." |
| 401                               | UnauthorizedException              | 401                           |
| 403                               | ForbiddenException                 | 403                           |
| 5xx                               | AccountServiceUnavailableException | 503                           |
| əlaqə yoxdur (RetryableException) | handler-də tutulur                 | 503                           |

account-ms-in JSON xəta cavabındakı message sahəsi oxunmalı və mümkün olduqda exception mesajına qoyulmalıdır.

### 4.3 RequestInterceptor (token relay)

payment-ms-ə gələn sorğunun Authorization başlığı account-ms-ə gedən Feign sorğusuna eyni ilə köçürülür.

- Cari sorğu RequestContextHolder ilə alınır.

- Başlıq yoxdursa, interceptor heç nə əlavə etmir. Bu halda account-ms 401 qaytarır və ErrorDecoder bunu 401-ə çevirir.

- Interceptor həm də X-Request-Id başlığı əlavə edir. Gələn sorğuda varsa onu ötürür, yoxdursa yeni UUID yaradır. account-ms bu id-ni log-a yazmalıdır.

```java
public class AccountClientConfig {
    @Bean
    public RequestInterceptor authRelayInterceptor() { /* sizin kodunuz */ }

    @Bean
    public ErrorDecoder accountErrorDecoder() { /* sizin kodunuz */ }
}
```

## 5. Texniki tələblər

| Mövzu                 | Tələb                                                                                                                                   |
|-----------------------|-----------------------------------------------------------------------------------------------------------------------------------------|
| Dil və framework      | Java 21, Spring Boot 3.x                                                                                                                |
| Build                 | Gradle (wrapper ilə: gradlew repoda olmalıdır)                                                                                          |
| DB                    | Hər servisin öz PostgreSQL konteyneri. account-db portu 5432, payment-db portu 5433                                                     |
| Docker                | Hər layihənin öz Dockerfile-ı (multi-stage) və docker-compose.yml-ı var. docker compose up --build -d servisi və bazasını qaldırmalıdır |
| Servislər arası əlaqə | İki compose ayrı şəbəkədədir. payment-ms account-ms-ə host.docker.internal:8081 üzərindən çatır                                         |
| Konfiqurasiya         | URL, DB məlumatları və JWT secret application.yml ilə environment dəyişənlərindən oxunur                                                |
| API sənədləşməsi      | Hər servisdə Swagger UI (springdoc) olur: /swagger-ui.html                                                                              |
| Validasiya            | Request DTO-larda @Valid və Bean Validation annotasiyaları                                                                              |
| Xəta formatı          | Hər iki servis eyni JSON qaytarır: status, message, timestamp, path                                                                     |
| Kod strukturu         | Paketlər: controller, service, repository, entity, dto, exception, config, client (yalnız payment-ms-də). Lombok istifadəsi sərbəstdir  |
| Test datası           | Hər servisdə data.sql olur: ən azı 5 user, 8 hesab, 20 ödəniş. Biri ADMIN olur                                                          |

## 6. Qəbul meyarları

Təhvil zamanı aşağıdakı ssenarilərin hər biri Swagger və ya Postman-da göstərilir. Hər biri işləməlidir.

- [ ] Hər iki servis docker compose up --build -d ilə xətasız qalxır. Swagger UI açılır.

- [ ] Qeydiyyat və login işləyir. Login cavabında JWT qayıdır, bazada şifrə BCrypt hash kimi görünür.

- [ ] Token-siz GET /api/accounts/my sorğusu 401 JSON qaytarır.

- [ ] USER rolu ilə GET /api/users sorğusu 403 qaytarır, ADMIN ilə 200 qaytarır.

- [ ] Token ilə mövcud, ACTIVE və valyutası uyğun hesaba ödəniş 201 qaytarır. payments cədvəlində account_id düzgün yazılır.

- [ ] payment-ms-ə token-siz ödəniş sorğusu 401 qaytarır: account-ms 401 verir, ErrorDecoder onu ötürür.

- [ ] Olmayan hesab nömrəsi 404 və "Hesab tapılmadı" mesajı qaytarır.

- [ ] BLOCKED hesab və ya fərqli valyuta 400 qaytarır.

- [ ] account-ms dayandırılanda (docker stop account-ms) ödəniş sorğusu 503 qaytarır, 500 yox.

- [ ] Eyni X-Request-Id həm payment-ms, həm də account-ms log-unda görünür.

## 7. Bonus tapşırıqlar

Məcburi deyil, hər biri əlavə bal verir.

1.  **Sahiblik yoxlaması.** USER yalnız öz hesabından ödəniş edə bilər. by-number endpoint-i hesab başqasına aiddirsə 403 qaytarır, ADMIN-ə isə icazə verilir.

2.  **Balansın azalması.** account-ms-ə POST /api/accounts/by-number/{n}/debit endpoint-i əlavə edin. payment-ms onu Feign ilə çağırır, balans çatmırsa 400 qaytarır.

3.  **Resilience4j.** Feign çağırışına circuit breaker və fallback əlavə edin.

4.  **Feign logging.** Yalnız AccountClient üçün Logger.Level.BASIC qurun.

5.  **Testlər.** ErrorDecoder üçün unit test yazın: hər status düzgün exception-a çevrilməlidir. payment-ms üçün WireMock ilə inteqrasiya testi yazın.

6.  **Flyway.** ddl-auto: update əvəzinə migration skriptləri istifadə edin.

## 8. Təhvil və qiymətləndirmə

**Təhvil:** hər layihə üçün ayrıca GitHub reposu (account-ms, payment-ms). README-də qaldırma əmrləri, test istifadəçilərinin login məlumatları və Swagger linkləri olmalıdır. Təhvil tarixi hələ müəyyən edilməyib.

| Hissə                                                            | Bal     |
|------------------------------------------------------------------|---------|
| Security: JWT, filter, rollar, 401/403 JSON                      | 25      |
| ErrorDecoder: status → exception, 503 halları                    | 15      |
| RequestInterceptor: token relay, X-Request-Id                    | 15      |
| account-ms: cədvəllər, endpoint-lər, DTO                         | 15      |
| Feign client və ödəniş qaydaları                                 | 10      |
| Docker Compose, Dockerfile, iki ayrı DB                          | 10      |
| Kod keyfiyyəti: struktur, validasiya, vahid xəta formatı, README | 10      |
| **Cəmi**                                                         | **100** |
| Bonus: hər tapşırıq +5, maksimum +20                             | +20     |

Servis qalxmırsa, qalan hissələr yoxlanmır. Bal yalnız kodun göstərildiyi hissələrə verilir.
