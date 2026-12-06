# Idempotency, distributed transaction (saga) və payment-ms security

Bu sənəd account-ms + payment-ms üçün analizdə tapılan problemlərin həllidir. Əsas spec: `Tapsiriq_Account_Payment_mikroservisleri.md`.

## Tapılan problemlər

1. Client `POST` sorğusunu təkrar göndərsə ikinci resurs yaranır (iki ödəniş, iki debit, iki hesab).
2. account-ms debit idempotent deyil, ledger yoxdur: debit keçib cavab timeout olsa təkrar cəhd pulu ikinci dəfə çıxır.
3. PENDING ödənişləri heç kim sonuca çatdırmır, əbədi PENDING qalırlar.
4. Arxa planda işləyən prosesin user tokeni yoxdur.
5. payment-ms-də Security yoxdur: `GET /api/payments/**` tokensiz hamıya açıqdır.

## Qərarlar

- 2PC/XA yoxdur. Saga (orchestration), orkestrator payment-ms-dir.
- JWT alqoritmi hər iki servisdə açıq yazılır: HS256. Secret ortaqdır (`JWT_SECRET`).
- Daxili əməliyyatlar (debit, reverse) yalnız `SERVICE` rolu ilə çağırılır. payment-ms onları öz servis tokeni ilə çağırır; hesab sorğusunu (`by-number`) user tokeni ilə (sahiblik yoxlaması account-ms-dədir).
- Client tərəfli idempotency generic mexanizmdir: `idempotency_keys` cədvəli + `@Idempotent` annotasiyası. Hər user-facing `POST` endpoint-ə taxılır. İstisna: login (cavabda token var, bazada saxlanmır), register (email unique ilə təbii idempotentdir), daxili SERVICE endpoint-ləri (onların öz biznes reference-i var).
- Servislər arası idempotency biznes reference ilədir: `payments.reference` (UUID) -> account-ms ledger `account_transactions.reference`.
- Debit-in "qəti rədd" cavabları yalnız 400 və 404-dür. Qalan hər şey (401, 403, 409, 5xx, timeout, circuit open) "nəticə bilinmir" sayılır, ödəniş PENDING qalır.
- PENDING ödəniş kor-koranə EXPIRED edilmir: debit keçmiş ola bilər. Expire = compensation: account-ms-də reverse çağırılır (debit varsa pul qaytarılır, yoxdursa reference VOID edilir ki, gec gələn debit tətbiq olunmasın), yalnız sonra EXPIRED.

## 1. Generic idempotency (hər iki servis, eyni kod, öz paketində)

Paket: `idempotency/`. Böyük layihədə bu paket ortaq kitabxanaya (common starter) çıxarılacaq, ona görə servis-spesifik heç nə bilmir.

### Cədvəl `idempotency_keys`

| Sütun | Tip | Qayda |
|---|---|---|
| id | bigint | PK identity |
| user_id | bigint | not null (caller-in id-si, `AuthUser.id`) |
| idempotency_key | varchar(64) | not null |
| request_path | varchar(255) | not null (`METHOD /uri`, məs. `POST /api/payments`) |
| request_hash | varchar(64) | not null, SHA-256 hex: method + uri + `@RequestBody` arqumentinin JSON-u |
| status | varchar(20) | `IN_PROGRESS`, `COMPLETED` |
| response_status | int | null (COMPLETED olanda dolur) |
| response_body | text | null |
| expires_at | timestamp | not null, `created_at + idempotency.ttl` |
| created_at, updated_at, version | | BaseEntity |

- `uk_idempotency_keys_user_id_key (user_id, idempotency_key)`, index `idx_idempotency_keys_expires_at`, check `status IN (...)`.
- Entity `IdempotencyKey`, enum `IdempotencyStatus`, `IdempotencyKeyRepository` (`findByUserIdAndIdempotencyKey`, `deleteByExpiresAtBefore`).

### Mexanizm

- `@Idempotent` (method-level, runtime) controller metoduna qoyulur. `IdempotencyAspect` (`@Around`) işləyir:
  1. Header `Idempotency-Key` (`IdempotencyAspect.HEADER`) cari sorğudan oxunur. Yoxdursa 400 `GEN-112 IDEMPOTENCY_KEY_MISSING`, `^[A-Za-z0-9-]{8,64}$` deyilsə 400 `GEN-113 IDEMPOTENCY_KEY_INVALID`.
  2. Caller `SecurityContextHolder`-dən `AuthUser`. Hash hesablanır.
  3. Əvvəlcə `(user_id, idempotency_key)` sətri axtarılır. Yoxdursa claim: `IN_PROGRESS` sətri `saveAndFlush` (eyni anda gələn iki sorğuda unique pozulsa, o sətir yenidən oxunur). Sətir varsa:
     - hash və ya path fərqlidir -> 422 `GEN-114 IDEMPOTENCY_KEY_REUSED` (`HttpStatus.UNPROCESSABLE_CONTENT`)
     - `IN_PROGRESS` -> 409 `GEN-115 IDEMPOTENCY_REQUEST_IN_PROGRESS` (yarımçıq qalmış sətir avtomatik götürülmür: yan təsir artıq baş vermiş ola bilər; TTL bitəndə silinir)
     - `COMPLETED` -> saxlanan cavab qaytarılır, metod çağırılmır, response header `Idempotent-Replayed: true`.
  4. `proceed()` uğurludur -> status + body saxlanır, `COMPLETED`. Status: nəticə `ResponseEntity`-dirsə onun statusu, deyilsə metoddakı `@ResponseStatus`, o da yoxdursa 200.
  5. `proceed()` exception atdı -> sətir silinir (claim buraxılır), exception yenidən atılır. Endpoint üçün qayda: nəticəsi bilinməyən yan təsirdən sonra exception atma, `202 Accepted` + PENDING resurs qaytar.
- Replay: metodun return tipi `ResponseEntity<T>`-dirsə `ResponseEntity.status(saved).body(T)`, deyilsə `T` (JSON-dan `JsonMapper` ilə).
- Aspect controller-lərdə transaction olmadığına güvənir (hər repository çağırışı öz commit-i ilə gedir).
- `IdempotencyProperties` (`idempotency.ttl: 24h`, `idempotency.cleanup.fixed-delay: 1h`). `IdempotencyCleanupJob`: `@Scheduled` müddəti bitmiş sətirləri silir.
- OpenAPI: `@Idempotent` olan əməliyyatlara `Idempotency-Key` header parametri (required) və GEN-112..115 cavabları avtomatik əlavə olunur (`OpenApiConfig`-in mövcud customizer-ində).
- Scheduling: `config/SchedulingConfig` `@EnableScheduling`, `scheduling.enabled` true olanda (default true, test yml-də false; testlər job metodlarını birbaşa çağırır).

## 2. account-ms

### Hazırdır (dəyişmə)
- `Role { USER, ADMIN, SERVICE }`, debit `hasRole(SERVICE)`, `DebitRequest(amount, reference)`, `AccountResponse.userId`, `JwtService` HS256.
- `AccountService.debit`: `findWithLockByAccountNumber` (PESSIMISTIC_WRITE), ledger-də reference varsa (eyni hesab+məbləğ) replay, fərqlidirsə 409 `ACC-404`.

### Yenilər
- Ledger növləri: `TransactionType { DEBIT, REVERSAL, VOID }`. `003` changeset hələ heç bir canlı bazaya tətbiq olunmayıb, onu dəyişmək olar: unique `(reference, type)` (`uk_account_transactions_reference_type`), check `type IN ('DEBIT','REVERSAL','VOID')`.
- Repository: `findByReferenceAndType`, `existsByReference`.
- Debit: kiliddən sonra əvvəlcə reference bağlıdırmı yoxlanır: REVERSAL və ya VOID varsa -> 409 `ACC-405 DEBIT_REFERENCE_CLOSED` (DEBIT olsa belə: reverse olunmuş debitin təkrarı da 409 alır). Yalnız bundan sonra reference ilə DEBIT varsa replay (indiki kimi).
- Reverse (compensation): `POST /api/accounts/by-number/{accountNumber}/reverse`, body `DebitRequest(amount, reference)`, yalnız SERVICE. Hesab kilidlənir, sonra:
  - REVERSAL və ya VOID artıq varsa -> heç nə etmir, cari hesab (idempotent);
  - DEBIT varsa -> hesab+məbləğ yoxlanır (fərqlidirsə 409 `ACC-404`), balans artırılır, REVERSAL sətri yazılır (status yoxlanmır: pul hər halda qaytarılır);
  - DEBIT yoxdursa -> balans dəyişmir, VOID sətri yazılır.
  - Cavab `AccountResponse`.
- `POST /api/accounts` (hesab açma) `@Idempotent` olur.

## 3. payment-ms

### Hazırdır (dəyişmə)
- Security (resource server, `AuthUser`, `ServiceTokenProvider.bearer()`, AUTH-200/203/204).
- `payments.user_id` (hesab sahibi), `payments.reference` (UUID), indekslər.

### Verilənlər (dəyişiklik)
- `002` changeset hələ canlı bazaya tətbiq olunmayıb: oradan `idempotency_key` sütunu və onun unique-i çıxarılır; status check `chk_payments_status` yenidən qurulur: `PENDING, COMPLETED, FAILED, EXPIRING, EXPIRED`.
- `Payment.idempotencyKey` və `findByIdempotencyKey` silinir. `PaymentStatus`-a `EXPIRING`, `EXPIRED`.
- Repository: `findByStatusAndCreatedAtBeforeOrderByIdAsc` (expiry job), `findByStatusAndCreatedAtBetweenOrderByIdAsc` (retry job), `findByStatusAndIdGreaterThanOrderByIdAsc(status, id, Limit)` (EXPIRING-lər üçün, fırlanan batch).

### Feign
- `AccountResponse` + `userId`. `DebitRequest(amount, reference)` (reference = `payment.getReference().toString()`).
- `AccountClient.debit(@RequestHeader(AUTHORIZATION) String authorization, accountNumber, request)` və `reverse(...)` eyni imza ilə. Fallback factory-yə `reverse` əlavə olunur.
- `HeaderRelayInterceptor`: template-də `Authorization` artıq varsa toxunmur.

### POST /api/payments
- `@Idempotent`. Controller `ResponseEntity<PaymentResponse>` qaytarır: COMPLETED -> 201, PENDING -> 202.
- Axın: hesab (user tokeni) -> ACTIVE + valyuta -> `Payment` PENDING (`userId = account.userId`, `reference = UUID.randomUUID()`) save -> debit (servis tokeni). Uğur -> COMPLETED. 400/404 -> FAILED, exception atılır. Qalan hər şey -> PENDING qalır və PENDING cavab qaytarılır (exception yox). COMPLETED save alınmasa da PENDING cavab.
- `PaymentOutcomeUnknownException` və `PAYMENT_OUTCOME_UNKNOWN` (PAY-503) silinir; PAY-503 nömrəsi bir daha istifadə olunmur.

### Arxa plan job-ları (saga recovery)
- `PaymentRetryJob` (`payment.jobs.retry.fixed-delay: 30s`, `retry-after: 30s`, `batch-size: 50`): `created_at` dəyəri `now - expire-after` ilə `now - retry-after` arasında olan PENDING-lər üçün (`findByStatusAndCreatedAtBetweenOrderByIdAsc`) eyni debit addımı eyni reference ilə: uğur -> COMPLETED, 400/404 -> FAILED (401/403 olsa ERROR loq: servis tokeni rədd edilib, konfiqurasiya problemi), qalanı -> PENDING (növbəti dövr). `expire-after`-dən köhnə PENDING-lərə toxunmur: onlar yalnız expiry job-undur. Əks halda retry ilə expiry eyni ödənişi eyni anda götürür, debit və reverse yarışır.
- `PaymentExpiryJob` (`payment.jobs.expiry.fixed-delay: 1m`, `expire-after: 15m`, `batch-size: 50`):
  1. `created_at < now - expire-after` olan PENDING-ləri götürür, statusu `EXPIRING` edib save edir (claim; `@Version` toqquşması olsa bu sətir ötürülür: retry job onu artıq tamamlayıb).
  2. Bütün EXPIRING-lər üçün `reverse` (servis tokeni, eyni reference və məbləğ). Uğur -> `EXPIRED`. Xəta -> EXPIRING qalır, növbəti dövr təkrar. 5xx, timeout, circuit open INFO loqdur (keçici). 4xx (məs. 409 məbləğ uyğun gəlmir) ERROR loqdur (id, reference, kod): bu verilənlər uyğunsuzluğudur, özü düzəlmir, insan baxmalıdır. EXPIRING-lər fırlanan batch ilə oxunur: job yaddaşda son işlənən id-ni saxlayır, növbəti dövr ondan böyük id-lərdən başlayır, batch dolmayanda yenidən əvvəldən. Belə ki, daim 4xx alan köhnə sətirlər sonrakı compensation-ları bloklamır.
  - Niyə təhlükəsizdir: retry job debit edib COMPLETED save etməzdən əvvəl expiry EXPIRING claim etsə, retry-nin save-i `@Version` ilə düşür və reverse debit-i qaytarır: nəticə EXPIRED + pul geri. Retry əvvəl COMPLETED save etsə, expiry claim-i düşür.
- Hər iki job loq yazır (id, köhnə -> yeni status).

### Ownership (GET)
- `GET /api/payments/{id}`: USER başqasının ödənişini istəsə 404 `PAYMENT_NOT_FOUND`. ADMIN hamısını görür.
- `GET /api/payments?accountNumber=`: USER üçün `userId` filtri ilə, ADMIN üçün filtrsiz.
- Controller-də `@Parameter(hidden = true) @AuthenticationPrincipal AuthUser authUser`.

### OpenAPI
- `openapi*.properties` (az/en/ru): 201/202 fərqi, Idempotency-Key, sahiblik, PENDING -> retry -> EXPIRED izahı.

## 4. Testlər

Unit, integration (WireMock), feature (Testcontainers). Assert-lər status, ErrorCode, tip üzrə; lokallaşdırılmış mətn MessageSource-dan. Test profili `@ActiveProfiles("test")` ilə (build.gradle system property yox).

## Bilərəkdən edilməyənlər (böyük layihənin standartına yazılır)

- Outbox + Kafka, inbox (processed messages) cədvəli.
- ShedLock: bir neçə instans job-ları paralel işlədə bilər; idempotent debit/reverse, EXPIRING claim və `@Version` sayəsində pul baxımından təhlükəsizdir, sadəcə artıq iş görülür.
- Auth server (Keycloak / Spring Authorization Server), RS256 + JWKS, client credentials: indi ortaq HS256 secret istifadə olunur, secret-i bilən hər servis token yarada bilər.
- `idempotency` paketi iki servisdə kopyadır; böyük layihədə ortaq modula çıxır.
