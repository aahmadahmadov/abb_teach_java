# CLAUDE.md

Spring Boot microservices workspace. Every service is an independent Gradle project with its own PostgreSQL database and its own `docker-compose.yml`. Services talk over HTTP (OpenFeign) with JWT; there is no shared database and no distributed transaction.

This file is generic: copy it (with `.claude/`) into a new microservice project and replace only the **Service catalog** section.

## How we work

1. **Spec**: the task comes as a markdown spec (`docs/features/*.md`) or a user request.
2. **Design doc**: for anything that touches more than one service, adds a table, a remote call, a job or money logic, `java-architect` writes `docs/features/<Name>.md` first. Decisions that belong to the user are asked, not guessed.
3. **Agent team**: implementation goes through the agents in `.claude/agents/` following the `implement-feature-spec` skill. The main session orchestrates, verifies and reports; it does not write feature code itself.
4. **Done** means: `./gradlew check` green in every touched service (tests + JaCoCo >= 90 %), live e2e for cross-service or money flows, review passed, standards updated if a new rule appeared.

## Skills (load before the matching work)

| skill | when |
|---|---|
| `ms-conventions` | any Java / YAML / properties / Gradle / Docker change |
| `ms-security` | tokens, roles, URL rules, ownership, 401/403 |
| `ms-inter-service` | Feign clients, remote errors, circuit breaker, header relay |
| `ms-idempotency-saga` | any POST, any cross-service write, jobs that change state, balances |
| `ms-testing` | any test, and before calling a change done |
| `user-facing-messages` | any ErrorCode, validation or bundle text (az / en / ru) |
| `run-and-verify-ms` | build, run, curl, psql, logs, live e2e |
| `ms-new-service` | creating a new service |
| `implement-feature-spec` | orchestrating a spec with the agents |

## Non-negotiables

- A service owns its data; others call its API. No 2PC: cross-service writes are sagas with a business `reference`, retry and compensation.
- Every user-facing create `POST` is `@Idempotent` (`idempotency_keys` table). After an unknown remote outcome return `202` with a PENDING resource, never throw.
- Only a definitive remote answer (400/404 from the owner's rules) may mark a saga FAILED.
- Liquibase changesets that may have run are never edited; fix forward. `ddl-auto: validate`.
- Every error is an `ErrorCode` (service prefix + range) with texts in all three bundles; `HttpStatus` constants, never magic numbers.
- Shared packages (`idempotency/`, `logging/`, `exception/`, security base classes) are identical in every service; change all copies together.
- Secrets only in `.env` (git- and docker-ignored). Never print a secret or token, never log one.
- Never delete docker volumes, never change data by hand, never commit or push unless the user asks.
- Junior-readable code, enums for value sets, no comments unless asked, nothing beyond the spec.

## Commands

```bash
cd <service> && ./gradlew check                 # tests + coverage gate
cd <service> && docker compose up -d --build <service>   # rebuild app, keep db volume
docker logs <service> 2>&1 | grep <X-Request-Id>  # follow one request
```

## Service catalog (project specific: replace in a new project)

| service | role | port | db (host port) | ErrorCode prefixes | calls |
|---|---|---|---|---|---|
| account-ms | issuer (users, login, JWT), accounts, balance ledger | 8081 | accountdb (5432) | GEN-1xx, AUTH-2xx, USR-3xx, ACC-4xx | none |
| payment-ms | payments, saga orchestrator (debit / reverse on account-ms), retry and expiry jobs | 8082 | paymentdb (5433) | GEN-1xx, AUTH-2xx, PAY-5xx, PAY-6xx (account-ms call errors) | account-ms: reads with the user token, debit / reverse with a SERVICE token |

- Package root `com.spring_boot.<service_name>`, Java 26, Spring Boot 4.1.
- `JWT_SECRET` is the same in every service (HS256). Roles: USER, ADMIN, SERVICE.
- Design docs: `docs/features/Tapsiriq_Account_Payment_mikroservisleri.md` (original task), `docs/features/Idempotency_ve_Saga.md` (idempotency + saga design).
- Next free: port 8083, db port 5434, prefix block 7xx.

## Known limits (accepted, upgrade when the project needs it)

- Shared HS256 secret: any service can mint any token. Upgrade: auth server, RS256 + JWKS, client credentials.
- Jobs are not cluster-locked (safe through `@Version` and idempotent remote steps, but duplicate work on N instances). Upgrade: ShedLock.
- Synchronous saga only. Upgrade for multi-step / async flows: transactional outbox + broker, inbox on the consumer.
- Timestamps are `LocalDateTime`; a new project should prefer `Instant` / `TIMESTAMPTZ`.
- No tracing exporter configured (trace ids only in logs).
- One compose file per service using `host.docker.internal`; with many services use one shared network.
- Idempotency replay needs the byte-identical request; a replayed 202 is the snapshot at the time of the first call.
