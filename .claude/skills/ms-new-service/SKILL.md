---
name: ms-new-service
description: Bootstrap checklist for adding a new microservice to the workspace - what to copy from the reference services, ports and error prefix allocation, build.gradle, application.yml, security as resource server, shared packages (idempotency, logging, exception, i18n, OpenAPI), Liquibase start, docker compose, tests and the catalog entry in CLAUDE.md. Load when the task is "create a new service" or a spec introduces a service that does not exist yet.
---

# New service checklist

Copy, do not reinvent: `payment-ms` is the template for a resource-server service (most new services), `account-ms` only for the identity part. Rename packages `com.spring_boot.<old_ms>` -> `com.spring_boot.<new_ms>`.

## 0. Allocate (write into the root `CLAUDE.md` catalog first)

- Name `<name>-ms`, package `<name>_ms`, app port `808N`, host db port `543N`, db `<name>db`.
- ErrorCode prefix (3 letters) and its hundred block; its `<SVC>-6xx` block for remote-call errors.
- Which services it calls and which call it; which token each call uses (`ms-inter-service`).

## 1. Project skeleton

- `settings.gradle`, `gradlew` + wrapper, `build.gradle` from `payment-ms` (drop OpenFeign/Resilience4j/WireMock if it calls nobody). Keep `jacoco` with the 90 % `check` gate and `test { systemProperty 'spring.liquibase.contexts', 'dev' }`.
- `Dockerfile`, `.dockerignore` (with `.env`), `.gitignore` (with `.env`), `docker-compose.yml` (db + app, healthcheck, named volume), `.env.example` with placeholders, `README.md` (purpose, endpoints, run, env).

## 2. Copied unchanged (only package names change)

| package / file | note |
|---|---|
| `config/` LocaleConfig, LanguageLocaleResolver, OpenApiConfig, ApiErrorCodes, SchedulingConfig | OpenApiConfig title/description keys per service |
| `exception/` BaseException, BadRequest, NotFound, Conflict, Unauthorized, Forbidden, GlobalExceptionHandler | |
| `dto/response/ErrorResponse` | |
| `entity/BaseEntity` | |
| `logging/` LoggingAspect, RequestIdFilter | pointcut packages |
| `idempotency/` whole package + its changeset | |
| `security/` SecurityConfig, AuthUser, RestAuthenticationEntryPoint, RestAccessDeniedHandler, `jwt/` JwtProperties, JwtAuthUserConverter, ServiceTokenProvider (only if it calls others), UserMdcFilter | URL rules per service |
| `enums/` Role, ValidationMessage, ErrorCode (GEN + AUTH entries, then own block) | |
| `i18n/` messages*.properties and openapi*.properties (GEN, AUTH, idempotency, validation keys) | three languages |
| tests: TestcontainersConfig, MessageBundlesTest, GlobalExceptionHandlerTest, LoggingAspectTest, RequestIdFilterTest, IdempotencyAspectTest, IdempotencyKeyRepositoryTest, security tests, IntegrationTestBase | |

Shared code is copied byte-for-byte except package names; a fix in one copy is applied to every service in the same change (`diff` them). When the project grows past 3-4 services, move these into a shared Gradle library (`common-web`, `common-security`, `common-idempotency`) instead of copying.

## 3. application.yml

`server.port`, `spring.application.name`, `spring.config.import: optional:file:.env[.properties]`, datasource from env, `jpa.open-in-view: false`, `ddl-auto: validate`, liquibase master + `contexts: ${DB_SEED_CONTEXTS:prod}`, messages basename, `jwt.secret: ${JWT_SECRET}` (+ `service-token-expiration: 5m` if it calls others), `idempotency.*`, springdoc, `openapi.server-url`, tracing, the shared log pattern. Remote URLs `<remote>-service.url: ${<REMOTE>_SERVICE_URL}`.

`src/test/resources/application-test.yml`: test `jwt.secret`, `scheduling.enabled: false`.

## 4. Database

`001-...` first table, the idempotency changeset, `100-seed-data.yaml` (`context: dev`). Rules in `ms-conventions`.

## 5. Domain

Spec -> design doc (`docs/features/<Name>.md`) -> agents (`implement-feature-spec`). Saga or money rules: `ms-idempotency-saga`.

## 6. Done when

- `./gradlew check` green, coverage >= 90 %.
- `docker compose up -d --build` starts; `/swagger-ui.html` shows all three languages; a protected endpoint returns 401 JSON without a token and 200 with an issuer token.
- Catalog in `CLAUDE.md` and the service README updated.
