---
name: ms-idempotency-saga
description: How money-like or multi-service writes stay correct without a distributed transaction - client Idempotency-Key (idempotency_keys table + @Idempotent), business reference between services, ledger with pessimistic lock, orchestrated saga statuses, retry and expiry jobs, compensation (REVERSAL/VOID), 201 vs 202. Load before writing or reviewing any POST endpoint, any cross-service write, any background job that changes state, or any ledger/balance code.
---

# Idempotency and saga (no 2PC)

Two databases never share a transaction. We never use XA/2PC. Every cross-service write is a **saga**: local steps, each idempotent, each retryable, with a compensation for the steps that cannot simply be retried.

## 1. Client idempotency: `idempotency_keys` + `@Idempotent`

Every user-facing `POST` that creates something gets `@Idempotent` on the controller method.

Do NOT put it on:
- login (the response holds a token; we never store tokens),
- register-like endpoints that are naturally idempotent through a unique business key (email),
- internal SERVICE endpoints (they carry a business `reference`, see 2).

The mechanism lives in the self-contained package `idempotency/` (entity, enum, repository, aspect, properties, cleanup job, exception). It is identical in every service except the package name; in a multi-service project it moves to a shared library unchanged. Never put service-specific code into it.

| column | rule |
|---|---|
| user_id | caller `AuthUser.id`, NOT NULL. A caller without user id (SERVICE token) gets 403 AUTH-204 |
| idempotency_key | header `Idempotency-Key`, `^[A-Za-z0-9-]{8,64}$` |
| request_path | `METHOD /uri` |
| request_hash | SHA-256 hex of method + uri + JSON of the `@RequestBody` argument |
| status | IN_PROGRESS, COMPLETED |
| response_status / response_body | filled on COMPLETED |
| expires_at | created + `idempotency.ttl` (24h) |

Unique `(user_id, idempotency_key)`. Flow of `IdempotencyAspect`:

1. Missing header 400 GEN-112, bad format 400 GEN-113.
2. Look the key up first. Not found: claim with `saveAndFlush` (IN_PROGRESS). A unique violation here means a parallel request won: read again; if still nothing, rethrow the original exception.
3. Existing row: other hash or path 422 GEN-114; IN_PROGRESS 409 GEN-115 (never taken over automatically: the side effect may already have happened; TTL cleans it); COMPLETED: replay stored status + body, header `Idempotent-Replayed: true`, method not called.
4. Method returned: store status (`ResponseEntity` status, else `@ResponseStatus`, else 200) and body, COMPLETED. If that save fails, log error and still return the real result.
5. Method threw: delete the claim (a failing delete is logged, the original exception is rethrown) so the client may retry.

Endpoint contract that makes 5 safe: **after a durable side effect whose outcome is unknown, do not throw**. Return `202 Accepted` with the resource in a PENDING state. Replay then returns that same 202 snapshot; the client polls `GET` for the final state.

Replay needs the identical request: `25.5` and `25.50` hash differently (same as Stripe). Document it in the API description.

The controller must not be `@Transactional` (claim and completion are separate commits). `@Valid` runs before the aspect, so an invalid body never consumes a key. `IdempotencyCleanupJob` deletes expired rows with one bulk JPQL `@Modifying` delete (derived `deleteBy...` loads row by row).

OpenAPI: `OpenApiConfig` adds the required header and GEN-112..115 to every `@Idempotent` operation automatically.

## 2. Service-to-service idempotency: business reference

The orchestrator generates a `reference` (UUID column on its own row, unique) before the first remote write and sends it with every retry of that step. The called service stores it in its ledger and treats a repeat as a replay.

Never derive the reference from a local auto-increment id (a reset DB would collide with an old ledger entry).

## 3. Ledger in the service that owns the balance

`<owner>_transactions(account_id FK, reference, type, amount > 0, balance_after)`, unique `(reference, type)`, types `DEBIT, REVERSAL, VOID` (add CREDIT etc. when a flow needs it).

Every balance operation, inside one `@Transactional`:

1. Lock the owning row first: `@Lock(PESSIMISTIC_WRITE) findWithLockBy...`. This serialises every operation on that balance, so the following checks are race free.
2. Is the reference **closed** (REVERSAL or VOID exists)? debit: 409 `<SVC>-405 DEBIT_REFERENCE_CLOSED`; reverse: no-op, return current state.
3. Does the same operation already exist? Same account and amount: replay (return current state, no second change). Different: 409 `<SVC>-404 DEBIT_REFERENCE_CONFLICT`.
4. Only now the business checks (status, balance), then change the balance and write the ledger row.

Order 2 then 3 then 4 matters: a replay must succeed even if the account was blocked afterwards, and a late debit after a compensation must never be applied.

Compensation `reverse(reference, amount)` (SERVICE only, idempotent, no status check: money always goes back): DEBIT exists: refund + REVERSAL row. No DEBIT: VOID row (balance unchanged) so a late debit is rejected.

## 4. Orchestrated saga in the calling service

Statuses for a one-remote-step flow: `PENDING -> COMPLETED | FAILED`, and `PENDING -> EXPIRING -> EXPIRED`.

Create:
1. Remote reads with the **user** token (ownership is checked by the owner service).
2. Local validation.
3. Save PENDING with a new `reference` (own commit; the service method is NOT `@Transactional` around remote calls).
4. Remote write with the **service** token.
   - success: COMPLETED, `201`.
   - **definitive rejection** (only 400 and 404 from the remote business rules): FAILED, rethrow (client sees the 4xx).
   - anything else (401, 403, 409, 5xx, timeout, circuit open, other 4xx): stay PENDING, return `202`. 401/403 here means our service token was rejected: log ERROR (configuration problem).
   - COMPLETED or FAILED save fails: stay PENDING, return 202 (never throw once a PENDING row exists: the job will act on it, a thrown error makes the client retry under a new key and the old row can still be charged).

Background jobs (`job/` package, `@Scheduled(fixedDelayString = "${...}")`, properties records, per item a fresh MDC `requestId` so both services' logs line up, one failing item never stops the batch, per-item logic lives in the service so it is unit-testable):

- **Retry job**: PENDING with `retry-after < age < expire-after`, same step, same reference. Success COMPLETED, 400/404 FAILED, rest stays PENDING.
- **Expiry job**: PENDING older than `expire-after`: claim to EXPIRING (`save` with `@Version`; `ObjectOptimisticLockingFailureException` = another process already moved it, skip). Then every EXPIRING: `reverse` with the service token, read as a rotating batch (in-memory cursor `id > lastId`, back to 0 when a batch is not full) so permanently failing rows never block later ones. Success EXPIRED. 5xx/unreachable stays EXPIRING (info log); a 4xx from reverse is a data inconsistency: ERROR log with id, reference, code.

Why it is safe: if expiry claims while retry is mid-debit, retry's COMPLETED save fails on `@Version` and reverse returns the money. If retry saves first, the expiry claim fails. Multiple instances only duplicate work (idempotent remote steps + `@Version`).

`SchedulingConfig`: `@EnableScheduling` + `@ConditionalOnProperty(name = "scheduling.enabled", havingValue = "true", matchIfMissing = true)`. Tests set it false and call job methods directly.

## 5. Not done yet, use when the project needs it

| need | standard answer |
|---|---|
| jobs on N instances without duplicate work | ShedLock (`@SchedulerLock`) |
| multi-step or async sagas, event-driven services | Transactional Outbox table + Kafka/RabbitMQ relay; consumer side inbox (processed message ids) table |
| step after the money step can fail | add compensation for each previous step, run in reverse order, each idempotent |
| one service calling many | orchestrator service owns the saga state table (`saga_id`, step, status, reference per step) |

## Review checklist

- Can any path change a balance twice, or lose a change (money moved but local row never COMPLETED and never compensated)?
- Is every remote write retried with the same reference?
- Is the lock taken before the ledger lookup? Is "closed" checked before "replay"?
- Does any code mark FAILED/EXPIRED on a non-definitive answer?
- Does an `@Idempotent` endpoint throw after an unknown side effect?
- Can a job batch get stuck on the same failing rows forever (fixed `ORDER BY id LIMIT n` without rotation)?
- Are config windows validated at startup (`retry-after < expire-after`)?
