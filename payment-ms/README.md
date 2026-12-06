# payment-ms

Ödənişləri saxlayır. Ödəniş yaratmazdan əvvəl hesabı account-ms-dən OpenFeign ilə alır və istifadəçinin token-ini ora ötürür.

## Qaldırma

```bash
cp .env.example .env   # bir dəfə, sonra DB_PASSWORD-u dəyişin
docker compose up --build -d
```

`.env` git-ə düşmür. Compose bazanın adını, istifadəçisini və şifrəsini oradan oxuyur, IDE-dən işə salanda da Spring onu `spring.config.import` ilə oxuyur. Konteynerdə `DB_URL` və `ACCOUNT_SERVICE_URL` compose-dakı `environment:` ilə əvəz olunur.

Cədvəl Liquibase ilə yaranır (`src/main/resources/db/changelog`), Hibernate yalnız yoxlayır (`ddl-auto: validate`). Test ödənişləri `db/changelog/data/data.sql`-dədir və yalnız `DB_SEED_CONTEXTS=dev` olanda yüklənir, prod-da bu dəyişən boş qoyulur.

Servis və onun bazası (payment-db) birlikdə qalxır. Ödəniş yaratmaq üçün account-ms də qalxmış olmalıdır (onun qovluğunda eyni əmr). payment-ms account-ms-ə `http://host.docker.internal:8081` ilə çatır, iki compose ayrı şəbəkədədir.

Dayandırmaq: `docker compose down` (bazanı da silmək üçün `docker compose down -v`).

## Portlar

| Nə         | Port |
|------------|------|
| payment-ms | 8082 |
| payment-db | 5433 |

Swagger UI: http://localhost:8082/swagger-ui.html

Swagger-də "Authorize" düyməsinə account-ms-in login cavabındakı accessToken yazılır.

Swagger mətnləri `src/main/resources/i18n/openapi*.properties`-dədir (az, en, ru), annotasiyalarda (`PaymentController`) yalnız açarlar var. Sənəd `Accept-Language` ilə dəyişir: `curl -H 'Accept-Language: en' http://localhost:8082/v3/api-docs`. Hər əməliyyatın xəta cavabları `@ApiErrorCodes`-dan (ErrorCode enum) avtomatik yaranır, xəta kodları cədvəli də.

## Test istifadəçiləri və hesablar

İstifadəçilər account-ms-dədir, hamısının şifrəsi `Test1234`-dür: admin@bank.az (ADMIN), aysel@bank.az, murad@bank.az, leyla@bank.az, tural@bank.az (USER).

| Hesab nömrəsi      | Sahibi        | Valyuta | Status  |
|--------------------|---------------|---------|---------|
| AZ0000000000000001 | aysel@bank.az | AZN     | ACTIVE  |
| AZ0000000000000002 | aysel@bank.az | USD     | ACTIVE  |
| AZ0000000000000003 | murad@bank.az | AZN     | ACTIVE  |
| AZ0000000000000004 | murad@bank.az | EUR     | BLOCKED |
| AZ0000000000000005 | leyla@bank.az | AZN     | ACTIVE  |
| AZ0000000000000006 | leyla@bank.az | USD     | CLOSED  |
| AZ0000000000000007 | tural@bank.az | EUR     | ACTIVE  |
| AZ0000000000000008 | admin@bank.az | AZN     | ACTIVE  |

## Endpoint-lər

| Metod | URL                                              | Təsvir                                                     |
|-------|--------------------------------------------------|------------------------------------------------------------|
| POST  | /api/payments                                    | Ödəniş yarat: accountNumber, amount, currency, description |
| GET   | /api/payments/{id}                               | Bir ödəniş                                                 |
| GET   | /api/payments?accountNumber=...&size=20&cursor=... | Hesabın ödənişləri, kursorla səhifələnir          |

Ödəniş axını: hesab account-ms-dən alınır, ACTIVE deyilsə və ya valyuta fərqlidirsə 400. Sonra ödəniş PENDING kimi yazılır və account-ms-də `POST /api/accounts/by-number/{n}/debit` çağırılır. Debit alınsa status COMPLETED olur (201), alınmasa FAILED olur və xəta qaytarılır (məs. balans çatmırsa 400 ACC-605).

Siyahı kursorla (keyset) səhifələnir: sıra həmişə yenidən köhnəyə (`id DESC`). Cavab `{"content": [...], "nextCursor": "MTQ", "hasNext": true}` formatındadır. İlk səhifə üçün `cursor` göndərilmir, növbəti səhifə üçün əvvəlki cavabdakı `nextCursor` göndərilir, son səhifədə `hasNext: false`, `nextCursor: null` olur. `size` default 20, ən çox 100 (`payment.pagination.default-size` / `max-size`), 100-dən böyük olsa 100 götürülür, 0 və ya mənfi 400 GEN-100. Yanlış kursor 400 GEN-110.

Niyə kursor: cədvəl limitsiz böyüyür, offset səhifələmə hər dəfə `count(*)` edir və `OFFSET` ilə əvvəlki sətirləri boşuna oxuyur. Kursorla `count` yoxdur, `OFFSET` yoxdur, sorğu `idx_payments_account_number_id (account_number, id)` indeksində birbaşa `id < kursor` yerindən başlayır.

## Xəta kodları

Xəta cavabı: `{"status": 404, "code": "PAY-500", "message": "...", "requestId": "test-req-0001", "timestamp": "...", "path": "..."}`. `requestId` cavabdakı `X-Request-Id` header-i ilə eynidir, dəstəyə bu dəyər göndərilir. Validasiya xətalarında əlavə `errors` (sahə və ya parametr -> mesaj) gəlir.

Mesajın dili `Accept-Language` header-indən (və ya `?lang=az|en|ru`) seçilir, default az. payment-ms `Accept-Language`-i account-ms-ə də ötürür, ona görə account-ms-dən gələn mesaj da eyni dildə olur.

| Kod     | HTTP | Nə vaxt                                                        |
|---------|------|----------------------------------------------------------------|
| GEN-100 | 400  | Validasiya xətası (body, `accountNumber` və ya `size` parametri) |
| GEN-101 | 500  | Daxili server xətası                                           |
| GEN-102 | 400  | Body oxunmadı (yanlış JSON, enum)                              |
| GEN-103 | 400  | Parametrin tipi yanlışdır                                      |
| GEN-104 | 400  | Mütləq parametr yoxdur                                         |
| GEN-105 | 405  | Metod dəstəklənmir                                             |
| GEN-106 | 404  | Ünvan tapılmadı                                                |
| GEN-107 | 409  | Baza məhdudiyyəti pozuldu                                      |
| GEN-108 | 409  | Eyni anda dəyişiklik (optimistic lock)                         |
| GEN-110 | 400  | Səhifə kursoru yanlışdır (nextCursor-dan götürülməyib)         |
| PAY-500 | 404  | Ödəniş tapılmadı                                               |
| PAY-501 | 400  | Hesab ACTIVE deyil                                             |
| PAY-502 | 400  | Valyuta hesabın valyutası ilə uyğun gəlmir                     |
| ACC-600 | 404  | account-ms 404 qaytardı (AccountNotFoundException)             |
| ACC-601 | 401  | account-ms 401 qaytardı (UnauthorizedException)                |
| ACC-602 | 403  | account-ms 403 qaytardı (ForbiddenException)                   |
| ACC-603 | 503  | account-ms 5xx qaytardı (AccountServiceUnavailableException)   |
| ACC-604 | 503  | account-ms-ə qoşulmaq olmadı və ya timeout (RetryableException) |
| ACC-605 | 400  | account-ms debit sorğusunu rədd etdi (məs. balans çatmır)      |
| ACC-606 | 503  | Circuit breaker açıqdır, account-ms çağırılmır                 |

ACC-6xx xətalarında `message` account-ms-in cavabındakı mesajdır (məs. "Hesab tapılmadı: AZ..."), cavabda mesaj yoxdursa payment-ms öz mətnini yazır.

## Bonus hissələr

- **Debit:** ödəniş account-ms-də balansı azaldır, status PENDING -> COMPLETED / FAILED.
- **Resilience4j:** `AccountClient` circuit breaker + `AccountClientFallbackFactory` ilə işləyir. Konfiqurasiya `application.yml`-da `resilience4j.circuitbreaker.configs.account-ms` qrupundadır (son 10 çağırış, ən azı 5, 50% xəta, 10 saniyə açıq). account-ms-in 400/401/403/404 cavabları circuit-i açmır və olduğu kimi qaytarılır, 5xx və əlaqə xətaları sayılır. Çağırış eyni thread-də gedir (`disable-thread-pool: true`), ona görə token və X-Request-Id ötürülməsi pozulmur.
- **Hesab nömrəsi validatoru:** `validation/AzAccountNumber` + `AzAccountNumberValidator` (`^AZ[0-9]{16}$`, null keçir, onu `@NotBlank` yoxlayır). `CreatePaymentRequest.accountNumber`-da və siyahının `accountNumber` parametrində işləyir, yanlış dəyər 400 GEN-100 qaytarır (`errors.accountNumber`).
- **Tracing:** Micrometer Tracing + OpenTelemetry bridge (`spring-boot-micrometer-tracing-opentelemetry`, `micrometer-tracing-bridge-otel`), `feign-micrometer` ilə `AccountClient` sorğularına W3C `traceparent` header-i əlavə olunur, ona görə account-ms eyni traceId-ni davam etdirir. Exporter asılılığı yoxdur, span-lar heç yerə göndərilmir, tracing yalnız log korrelyasiyası üçündür (`management.tracing.sampling.probability: 1.0`). X-Request-Id əvvəlki kimi qalır.
- **Log formatı:** `logging.pattern.level` hər sətirə `[payment-ms,traceId,spanId] [requestId]` yazır, Boot-un öz correlation hissəsi (`logging.pattern.correlation: ""`) söndürülüb ki, iki dəfə çıxmasın. `LoggingAspect` controller və client çağırışlarını INFO-da yalnız metod adı ilə yazır, arqumentlər yalnız DEBUG-da görünür (`password`, `accessToken` `***` ilə gizlədilir).
- **Feign logging:** yalnız `AccountClient` üçün `Logger.Level.BASIC` (`docker logs payment-ms | grep AccountClient`).
- **Testlər:** unit (service, mapper, ErrorDecoder hər status üçün, interceptor, fallback, handler, filter, locale), Testcontainers PostgreSQL ilə repository testi, WireMock ilə inteqrasiya testi (account-ms əvəzinə) və feature testlər (tam axın, dillər, Swagger sənədi).
- **Flyway** əvəzinə Liquibase istifadə olunur (sahibin seçimi).

## Testlər

Docker işləməlidir (Testcontainers PostgreSQL qaldırır):

```bash
docker run --rm -u $(id -u):$(getent group docker | cut -d: -f3) \
  -v /var/run/docker.sock:/var/run/docker.sock \
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal --add-host=host.docker.internal:host-gateway \
  -v "$PWD":/app -w /app gradle:9.8-jdk26 gradle test jacocoTestReport --no-daemon
```

JDK 26 lokal varsa: `./gradlew test jacocoTestReport`. Hesabat: `build/reports/jacoco/test/html/index.html`.

154 test, hamısı keçir. Coverage: line 96%, branch 89%, instruction 97%.

## curl ilə yoxlama

```bash
# 1. account-ms-də login, cavabdan accessToken-i götürürük (jq yoxdursa token-i əl ilə kopyalayın)
TOKEN=$(curl -s -X POST http://localhost:8081/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"aysel@bank.az","password":"Test1234"}' | jq -r .accessToken)

# 2. payment-ms-də ödəniş (201)
curl -s -i -X POST http://localhost:8082/api/payments \
  -H "Authorization: Bearer $TOKEN" \
  -H "X-Request-Id: test-req-0001" \
  -H "Content-Type: application/json" \
  -d '{"accountNumber":"AZ0000000000000001","amount":25.50,"currency":"AZN","description":"test"}'

# 3. hesabın ödənişləri: ilk səhifə
curl -s "http://localhost:8082/api/payments?accountNumber=AZ0000000000000001&size=2"
# {"content":[...],"nextCursor":"MTQ","hasNext":true}

# 4. növbəti səhifə: əvvəlki cavabdakı nextCursor
curl -s "http://localhost:8082/api/payments?accountNumber=AZ0000000000000001&size=2&cursor=MTQ"
```

Eyni `X-Request-Id` (test-req-0001) hər iki servisin log-unda görünür:

```bash
docker logs payment-ms | grep test-req-0001
docker logs account-ms | grep test-req-0001
```

Digər hallar: token-siz sorğu 401, `AZ0000000000009999` 404, `AZ0000000000000004` (BLOCKED) və ya fərqli valyuta 400, `docker stop account-ms` sonra ödəniş 503.
