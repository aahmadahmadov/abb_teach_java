# account-ms

İstifadəçiləri və bank hesablarını saxlayır. Qeydiyyat, login (JWT) və hesab əməliyyatları buradadır, payment-ms hesabı bu servisdən Feign ilə alır.

## Qaldırma

```bash
cp .env.example .env   # sonra .env-də DB_PASSWORD və JWT_SECRET-i doldurun
docker compose up --build -d
```

Servis və onun bazası (account-db) birlikdə qalxır. payment-ms-də ödəniş yaratmaq üçün account-ms işləyir vəziyyətdə olmalıdır.

Bütün gizli dəyərlər `.env`-dən oxunur (`.env` git-ə düşmür, `.env.example` isə nümunədir). `JWT_SECRET` üçün: `openssl rand -base64 32` (ən azı 32 bayt, base64), payment-ms-in `.env`-ində də eyni dəyər olmalıdır. IDE-dən işə salanda da `application.yml` eyni `.env`-i oxuyur.

Cədvəllər Liquibase ilə yaranır (`src/main/resources/db/changelog`), Hibernate yalnız yoxlayır (`ddl-auto: validate`). Test datası `db/changelog/data/data.sql`-dədir və yalnız `DB_SEED_CONTEXTS=dev` olanda yüklənir. Dəyişən verilməsə `prod` götürülür və seed işləmir (boş dəyər qoymayın, onda bütün changeset-lər, seed də daxil, işləyir).

Dayandırmaq: `docker compose down` (bazanı da silmək üçün `docker compose down -v`).

## Portlar

| Nə         | Port |
|------------|------|
| account-ms | 8081 |
| account-db | 5432 |

Swagger UI: http://localhost:8081/swagger-ui.html (JSON: http://localhost:8081/v3/api-docs)

Swagger sənədi üç dildədir: `Accept-Language: en` və ya `?lang=ru` göndərəndə bütün mətnlər (təsvirlər, parametrlər, xəta cədvəli) həmin dildə gəlir. Swagger annotasiyaları birbaşa controller-lərdədir, onlarda yalnız açar var, mətnlər `i18n/openapi*.properties`-dədir. Hər əməliyyatın xəta cavabları `@ApiErrorCodes` siyahısından `ErrorCode`-a görə avtomatik yaranır. `/api/auth/**` kilidsizdir, qalanları `bearerAuth` tələb edir.

## Test istifadəçiləri

Hamısının şifrəsi `Test1234`-dür.

| Email          | Rol   |
|----------------|-------|
| admin@bank.az  | ADMIN |
| aysel@bank.az  | USER  |
| murad@bank.az  | USER  |
| leyla@bank.az  | USER  |
| tural@bank.az  | USER  |

## Test hesabları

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

| Metod | URL                                     | Kim çağıra bilər | Təsvir                            |
|-------|-----------------------------------------|------------------|-----------------------------------|
| POST  | /api/auth/register                      | hamı             | Qeydiyyat, rol USER olur          |
| POST  | /api/auth/login                         | hamı             | Email + şifrə, cavabda JWT        |
| GET   | /api/users/me                           | USER, ADMIN      | Token sahibinin məlumatı          |
| GET   | /api/users?page=0&size=20&sort=email,desc | ADMIN          | Bütün istifadəçilər               |
| POST  | /api/accounts                           | USER, ADMIN      | Token sahibinə yeni hesab açır, `Idempotency-Key` header-i tələb olunur |
| GET   | /api/accounts/my                        | USER, ADMIN      | Token sahibinin hesabları         |
| GET   | /api/accounts/by-number/{accountNumber} | USER (öz hesabı), ADMIN | Nömrəyə görə hesab         |
| POST  | /api/accounts/by-number/{accountNumber}/debit | SERVICE (payment-ms) | Balansdan çıxır, body `{"amount": 100.00, "reference": "..."}` |
| POST  | /api/accounts/by-number/{accountNumber}/reverse | SERVICE (payment-ms) | Debit-i geri qaytarır (kompensasiya), body debit ilə eyni |

`/api/auth/**`, Swagger və `/error` açıqdır: JWT filter bu ünvanlarda işləmir (siyahı bir yerdədir, `SecurityConfig.PUBLIC_PATHS`), ona görə köhnə və ya səhv `Authorization` header-i login-ə mane olmur. `/api/users` (GET, HEAD və s.) yalnız ADMIN üçündür, `/api/users/me` hər daxil olmuş istifadəçiyə açıqdır.

Sahiblik: USER başqasının hesabını istəsə 403 (`ACC-401`) alır, ADMIN-ə hər hesab açıqdır.

Debit və reverse yalnız SERVICE rolu üçündür (payment-ms öz service token-i ilə çağırır), USER və ADMIN 403 `AUTH-204` alır. SERVICE token-i istifadəçi endpoint-lərinə (`/api/**`) girə bilmir.

Debit `reference` ilə idempotentdir və hər əməliyyat `account_transactions` ledger-inə yazılır (DEBIT, REVERSAL, VOID; `(reference, type)` unikaldır). Hesab sətri əvvəlcə kilidlənir (`PESSIMISTIC_WRITE`), sonra ardıcıllıq belədir:
1. reference artıq bağlanıbsa (REVERSAL və ya VOID var): 409 `ACC-405`.
2. Eyni reference ilə DEBIT varsa: eyni hesab və məbləğdirsə balans ikinci dəfə dəyişmir, cari hesab qaytarılır; fərqlidirsə 409 `ACC-404`.
3. Hesab ACTIVE olmalı (`ACC-402`) və balans kifayət etməlidir (`ACC-403`), sonra balans azalır və DEBIT yazılır.

Reverse: DEBIT varsa pul geri qaytarılır və REVERSAL yazılır; DEBIT yoxdursa VOID yazılır (balans dəyişmir, gec gələn debit 409 `ACC-405` alır); artıq bağlanıbsa heç nə etmir. Status yoxlanmır: pul həmişə geri qayıdır.

Idempotency (`POST /api/accounts`): eyni `Idempotency-Key` + eyni body ikinci hesab açmır, ilk cavab qaytarılır (header `Idempotent-Replayed: true`). Açar yoxdursa 400 `GEN-112`, formatı yanlışdırsa 400 `GEN-113`, başqa body ilə 422 `GEN-114`, ilk sorğu hələ gedirsə 409 `GEN-115`. Açarlar `idempotency_keys` cədvəlində 24 saat saxlanır, `IdempotencyCleanupJob` köhnələri silir.

`/api/users` səhifələnməsi Spring Data `Pageable`-dır: `size` default 20, 100-dən böyük dəyər 100-ə endirilir (hər ikisi yalnız `application.yml`-də, `spring.data.web.pageable`), `sort` yalnız `id` və `email` sahələrinə icazə verir: siyahı controller-də `@AllowedSortFields({"id", "email"})` ilə yazılıb, başqa sahə 400 `GEN-100` və `errors.sort` qaytarır.

## Xəta cavabı

```json
{"status": 404, "code": "ACC-400", "message": "AZ0000000000000099 nömrəli hesab tapılmadı. Hesab nömrəsini yoxlayıb yenidən cəhd edin.", "requestId": "test-12345678", "timestamp": "...", "path": "..."}
```

`requestId` cavabdakı `X-Request-Id` header-i ilə eynidir, dəstəyə yazanda bu dəyəri göndərin. `errors` sahəsi yalnız validasiya xətasında gəlir (sahə -> mesaj). Mesajın dili `?lang=en` parametri və ya `Accept-Language` header-i ilə seçilir (`az`, `en`, `ru`), heç biri yoxdursa `az`.

| Kod      | HTTP | Mesaj (az, qısa)                                                        |
|----------|------|-------------------------------------------------------------------------|
| GEN-100  | 400  | Bəzi sahələr düzgün doldurulmayıb (`errors` doludur)                    |
| GEN-101  | 500  | Gözlənilməz xəta baş verdi, X-Request-Id ilə dəstəyə yazın              |
| GEN-102  | 400  | Göndərilən məlumatı oxumaq mümkün olmadı (JSON, icazə verilən dəyər)    |
| GEN-103  | 400  | {0} parametri üçün göndərilən "{1}" dəyəri düzgün deyil                 |
| GEN-104  | 400  | {0} parametri göstərilməyib                                             |
| GEN-105  | 405  | Bu ünvan {0} sorğusunu qəbul etmir                                      |
| GEN-106  | 404  | {0} ünvanı tapılmadı                                                    |
| GEN-107  | 409  | Məlumat mövcud məlumatla ziddiyyət təşkil edir                          |
| GEN-108  | 409  | Məlumat eyni vaxtda başqa sorğu ilə dəyişdirildi                        |
| GEN-111  | 415  | Format qəbul edilmir, JSON və `Content-Type: application/json` göndərin |
| GEN-112  | 400  | `Idempotency-Key` header-i yoxdur                                       |
| GEN-113  | 400  | `Idempotency-Key` formatı yanlışdır                                     |
| GEN-114  | 422  | Açar başqa body ilə artıq istifadə olunub                               |
| GEN-115  | 409  | Bu açarla sorğu hələ icra olunur                                        |
| AUTH-200 | 401  | Bu əməliyyat üçün sistemə daxil olmalısınız                             |
| AUTH-201 | 401  | Email və ya şifrə yanlışdır                                             |
| AUTH-202 | 401  | Sessiyanızın vaxtı bitib, yenidən daxil olun                            |
| AUTH-203 | 401  | Sessiyanızı təsdiqləmək mümkün olmadı, yenidən daxil olun               |
| AUTH-204 | 403  | Bu əməliyyatı etməyə icazəniz yoxdur (məs. USER `/api/users` çağırır)   |
| USR-300  | 404  | İstifadəçi tapılmadı (ID: {0})                                          |
| USR-301  | 409  | {0} emaili artıq qeydiyyatdadır                                         |
| ACC-400  | 404  | {0} nömrəli hesab tapılmadı                                             |
| ACC-401  | 403  | {0} nömrəli hesaba girişiniz yoxdur                                     |
| ACC-402  | 400  | {0} nömrəli hesab aktiv deyil (status: {1}), debit olmur                |
| ACC-403  | 400  | {0} hesabında vəsait çatmır: balans {1}, məbləğ {2} (məs. `300.00 USD`) |
| ACC-404  | 409  | {0} referansı ilə başqa hesabdan və ya başqa məbləğlə debit olub         |
| ACC-405  | 409  | {0} referanslı əməliyyat ləğv edilib, debit olmur                       |

## Validasiya

| Annotasiya | Harada | Qayda | Xəta |
|------------|--------|-------|------|
| `@AzAccountNumber` | `GET /by-number/{accountNumber}`, `POST /by-number/{accountNumber}/debit` path dəyişəni | `AZ` + 16 rəqəm, məs. `AZ0000000000000001` | 400 `GEN-100`, `errors.accountNumber` |
| `@StrongPassword` | `RegisterRequest.password` (login-də yox) | ən azı bir böyük hərf, bir kiçik hərf, bir rəqəm; uzunluq `@Size(min = 8, max = 72)` ilə | 400 `GEN-100`, `errors.password` |
| `@AllowedSortFields({...})` | `GET /api/users` `Pageable` parametri, `@SortDefault`-un yanında | hər `sort` sahəsi annotasiyadakı siyahıda olmalıdır, sıralama yoxdursa keçir | 400 `GEN-100`, `errors.sort` (mesajda icazəli sahələr) |

Hamısı `validation` paketindədir, `null` dəyəri keçirir (boşluğu `@NotBlank` yoxlayır). Mesaj açarları: `validation.accountNumber.pattern`, `validation.password.strong`, `validation.sort.allowed` (sahələrin siyahısı annotasiyadan `{fields}` kimi gəlir).

## Loglar və tracing

Micrometer Tracing (OpenTelemetry bridge) hər sorğuya `traceId`/`spanId` verir və gələn W3C `traceparent` header-ini davam etdirir, ona görə payment-ms -> account-ms çağırışı hər iki servisin logunda eyni `traceId` ilə görünür. Exporter yoxdur (span heç yerə göndərilmir), tracing yalnız log korrelyasiyası üçündür. `management.tracing.sampling.probability: 1.0`.

Log sətri:

```
INFO [account-ms,<traceId>,<spanId>] [<requestId>] [user:<userId>] ... LoggingAspect : --> AccountController.getByAccountNumber
```

- `requestId`: `X-Request-Id` header-i (yoxdursa və ya formatı səhvdirsə server UUID yaradır), cavabda və xəta body-sində qayıdır
- `user`: JWT filter token yoxlanandan sonra MDC-yə `userId` qoyur, sorğu bitəndə silir; tokensiz sorğuda `anonymous`
- `LoggingAspect`: controller girişini INFO-da yalnız metod adı ilə yazır, arqumentlər yalnız DEBUG-da (`password`, `accessToken` `***` ilə), service-lər DEBUG-da
- INFO/WARN-də şəxsi məlumat yoxdur: xəta sətrində yalnız exception sinfinin adı və `ErrorCode` kodu (`<x- AuthController.register (3 ms) ConflictException USR-301`), `GlobalExceptionHandler` WARN-də metod, ünvan, status və kod yazır, arqumentlər yalnız DEBUG-da

## curl ilə yoxlama

```bash
# login, cavabdan accessToken-i götürürük (jq yoxdursa token-i əl ilə kopyalayın)
TOKEN=$(curl -s -X POST http://localhost:8081/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"aysel@bank.az","password":"Test1234"}' | jq -r .accessToken)

# öz hesablarım
curl -s http://localhost:8081/api/accounts/my -H "Authorization: Bearer $TOKEN"

# yeni hesab
curl -s -X POST http://localhost:8081/api/accounts \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"currency":"USD"}'

# debit və reverse yalnız SERVICE token-i ilə işləyir (payment-ms çağırır), USER token-i ilə 403 AUTH-204

# səhv hesab nömrəsi -> 400 GEN-100, errors.accountNumber
curl -s http://localhost:8081/api/accounts/by-number/abc -H "Authorization: Bearer $TOKEN"

# zəif şifrə -> 400 GEN-100, errors.password
curl -s -X POST http://localhost:8081/api/auth/register -H "Content-Type: application/json" \
  -d '{"firstName":"Test","lastName":"User","email":"weak@bank.az","password":"abcdefgh"}'
```

Ödəniş axını (login 8081-də, ödəniş 8082-də) payment-ms README-sindədir.

## Testlər

| Növ | Nə yoxlanılır | Harada |
|-----|---------------|--------|
| Unit (JUnit 5 + Mockito + AssertJ) | servislər, mapper-lər, JwtService, JWT filter (MDC `userId`), RequestIdFilter, LoggingAspect (maskalama), validator-lar, LanguageLocaleResolver, GlobalExceptionHandler (az/en/ru), i18n faylları (hər dildə eyni açarlar) | `src/test/java/.../service`, `mapper`, `security`, `logging`, `validation`, `config`, `exception` |
| İnteqrasiya (Testcontainers PostgreSQL) | Liquibase + `ddl-auto: validate` real bazada, repository sorğuları, `@Version`, `chk_accounts_balance` | `repository` |
| Feature (MockMvc, bütün tətbiq + Testcontainers) | register, login, hesab açma, sahiblik 403, ADMIN 200, debit, 401/403, validasiya az/en/ru, səhv hesab nömrəsi, zəif şifrə və icazəsiz `sort` 400, form göndərişi 415, köhnə token ilə login 200, USER HEAD `/api/users` 403, `?lang=-`, `requestId` = `X-Request-Id`, `/v3/api-docs` üç dildə | `feature` |

Docker işləməlidir (Testcontainers `postgres:16` qaldırır). Hostda JDK 26 yoxdursa gradle image ilə:

```bash
docker run --rm -u $(id -u):$(getent group docker | cut -d: -f3) \
  -v /var/run/docker.sock:/var/run/docker.sock \
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal --add-host=host.docker.internal:host-gateway \
  -v "$PWD":/app -w /app gradle:9.8-jdk26 gradle test jacocoTestReport --no-daemon
```

JDK 26 varsa sadəcə `./gradlew check`. Coverage hesabatı: `build/reports/jacoco/test/html/index.html`.

`./gradlew check` testləri və JaCoCo yoxlamasını (sətir coverage >= 90%) işlədir. Son nəticə: 224 test, hamısı keçir, sətir coverage 98.4%.
