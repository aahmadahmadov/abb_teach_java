---
name: ms-conventions
description: House rules for every Spring Boot microservice in this workspace - stack versions, package layout, entities (BaseEntity + @Version), Liquibase rules (never edit an applied changeset, backfill + HALT precondition, seed contexts), ErrorCode prefixes and ranges, exceptions, i18n bundles, OpenAPI from bundles, DTO records, MapStruct, transactions, logging and MDC, config and .env, Docker, code style. Load before writing, reviewing or fixing any Java, YAML, properties, Gradle or Docker file in a service.
---

# Microservice conventions

The reference implementations are `account-ms` (issuer, owns users and balances) and `payment-ms` (resource server, orchestrates a saga). When a rule here is unclear, copy what those two do.

## Stack

Java 26, Spring Boot 4.1.x, Gradle (one independent project per service, own `settings.gradle`, own wrapper), PostgreSQL 16, Liquibase YAML, `ddl-auto: validate`, `open-in-view: false`, Lombok, MapStruct 1.6.3 (+ `lombok-mapstruct-binding`), springdoc 3.x, Jackson 3 (`tools.jackson`; annotations stay `com.fasterxml.jackson.annotation`), Micrometer tracing (OTel bridge), AspectJ starter. Inter-service: Spring Cloud OpenFeign + Resilience4j (see `ms-inter-service`). Security: see `ms-security`.

## Package layout (`com.<org>.<service_name>`)

```
config/        OpenApiConfig, ApiErrorCodes, LocaleConfig, LanguageLocaleResolver, SchedulingConfig
controller/    thin: @Valid, AuthUser, call one service method, return DTO / ResponseEntity
service/       business rules, transactions, ownership
repository/    Spring Data interfaces
entity/        BaseEntity + entities
dto/request/   records with Bean Validation
dto/response/  records (+ ErrorResponse)
mapper/        MapStruct interfaces
enums/         every fixed value set + ErrorCode + ValidationMessage
exception/     BaseException, BadRequest/NotFound/Conflict/Unauthorized/Forbidden, GlobalExceptionHandler
validation/    custom constraint annotations + validators
security/      see ms-security
client/        Feign clients, see ms-inter-service
job/           @Scheduled jobs + their properties records
idempotency/   the shared idempotency package, see ms-idempotency-saga
logging/       LoggingAspect, RequestIdFilter
```

## Entities and Liquibase

- Every entity extends `BaseEntity`: `id` IDENTITY, `created_at` (`@CreationTimestamp`, not updatable), `updated_at` (`@UpdateTimestamp`), `@Version version NOT NULL`. `@Getter @Setter @NoArgsConstructor`, explicit `@Column(name, nullable, length/precision)` matching the changelog exactly.
- Enums: `@Enumerated(EnumType.STRING)` + a DB `CHECK` constraint listing the values. Money: `BigDecimal`, `NUMERIC(19,2)`, never double. Relations: `@ManyToOne(fetch = LAZY)` only; no bidirectional collections unless a use case reads them.
- Table names plural snake_case; constraint names `pk_/fk_/uk_/ck_/idx_<table>_<cols>`.
- Changelogs: `db/changelog/changes/NNN-<verb>-<what>.yaml`, one table or one change per file, master includes in order. Seed data `100-seed-data.yaml` with `context: dev`.
- **Never edit a changeset that may have run anywhere.** Fix forward with a new file. Renaming or editing is allowed only before the first apply.
- Adding a NOT NULL column to a table with data: add nullable, backfill (`update` / `sql`), add a `preConditions onFail: HALT` changeset that asserts no NULL remains, then `addNotNullConstraint`.
- Rebuilding a CHECK (new enum value): drop and add the constraint in one changeset.
- `spring.liquibase.contexts: ${DB_SEED_CONTEXTS:prod}` (safe default, dev data only when `.env` says `dev`). Tests set `dev` in Gradle `test { systemProperty 'spring.liquibase.contexts', 'dev' }`.
- Timestamps today are `LocalDateTime` / `TIMESTAMP`. For a new system prefer `Instant` / `TIMESTAMPTZ` (servers and DB in different zones). Decide once per project and keep it uniform.

## Errors

- `ErrorCode` enum: `CODE("PFX-nnn", "error.<area>.<name>", HttpStatus.X)`. Never a magic number for a status; always `HttpStatus`.
- Ranges, the same in every service: `GEN-100..199` general and idempotency, `AUTH-200..299` security, then one block of 100 per domain area of the service (`USR-300`, `ACC-400`, `PAY-500`), `<SVC>-600..699` errors about calling other services (the caller's prefix, see `ms-inter-service`). A new service picks a new 3-letter prefix and the next free hundred; write it in the root `CLAUDE.md` catalog.
- Throw `new NotFoundException(ErrorCode.X, args...)` etc.; exception classes take any ErrorCode (never one exception per error). `BaseException(ErrorCode, Object... args)` plus a constructor carrying a remote message for Feign errors.
- `GlobalExceptionHandler` builds `ErrorResponse(status, code, message, errors, requestId, timestamp, path)` with the message resolved from `MessageSource` in the request locale (`LocaleResolver.resolveLocale(request)`, works for filter errors too). 4xx logged WARN without stack, 5xx ERROR with stack. Unknown exceptions become GEN-101 with a generic text; never leak exception messages.
- Validation errors: GEN-100 + `errors` map field -> first message.

## i18n (az default, en, ru)

- `i18n/messages*.properties` for errors and validation, `i18n/openapi*.properties` for Swagger texts; `spring.messages.basename: i18n/messages,i18n/openapi`, `fallback-to-system-locale: false`. `messages.properties` is Azerbaijani.
- Every key exists in all three files (`MessageBundlesTest` enforces it). Text rules: `user-facing-messages` skill.
- Bean Validation messages go through `ValidationMessage.Keys.X` constants (`"{validation.required}"`), never literal strings in annotations.
- Language from `Accept-Language` via `LanguageLocaleResolver` (supported az, en, ru; default az).

## API

- Base path `/api/<plural-resource>`; lookups by business key `/by-number/{n}`; actions `POST /api/<res>/{key}/<verb>`.
- Lists: cursor or `Pageable` with `max-page-size: 100` and `@AllowedSortFields`.
- Status codes: create 201 (202 when the outcome is pending, see `ms-idempotency-saga`), read 200, validation 400, not signed in 401, role 403, not found or foreign 404, conflict 409, reused idempotency key 422.
- DTOs are records. Request records carry validation; response records carry `@Schema(description = "api.schema...")` keys. Mapping entity -> response with MapStruct (`componentModel = "spring"`), never by hand in services.
- OpenAPI: all descriptions are bundle keys resolved by `OpenApiConfig` per language; `ApiErrorCodes` annotation on each operation lists the ErrorCodes it can return, `OpenApiConfig` turns them into example responses. Auth and idempotency errors are added automatically.

## Service layer

- Class-level `@Transactional(readOnly = true)`, write methods `@Transactional`. Never a transaction around a remote call (save, commit, call, save again).
- Ownership check in the owning service (`checkOwner(entity, authUser)`: ADMIN passes, USER must own).
- Concurrency: `@Version` for normal updates (409 GEN-108), `PESSIMISTIC_WRITE` lock for balance-like rows (see `ms-idempotency-saga`).

## Logging

- `RequestIdFilter`: `X-Request-Id` in (or new UUID), put in MDC, echoed in the response header.
- MDC `userId` set in the security filter (`ms-security`). Pattern:
  `%5p [${spring.application.name:},%X{traceId:-},%X{spanId:-}] [%X{requestId:-}] [user:%X{userId:-anonymous}]`.
- `LoggingAspect` logs controller and service entry/exit with duration at INFO/DEBUG; args only at DEBUG and with secrets masked (`MASK = "***"`, params `password`, `accessToken`, `authorization`). The class is identical in every service except package names.
- Jobs put a fresh `requestId` in MDC per item and clear it in `finally`.
- Never log a password, token, full card/IBAN-like data or a request body with secrets.

## Config and environment

- `application.yml` only; secrets and per-machine values from env: `spring.config.import: optional:file:.env[.properties]`. `.env` is git-ignored and docker-ignored; `.env.example` is committed with placeholders and the command to generate secrets.
- Typed config with `@ConfigurationProperties` records (`JwtProperties`, `IdempotencyProperties`, job properties), `Duration` types (`30s`, `1h`).
- Tests: `src/test/resources/application-test.yml` + `@ActiveProfiles("test")`; `scheduling.enabled: false` there.
- Ports: service `808N`, its Postgres `543N` on the host, one `docker-compose.yml` per service (db + app, healthcheck, named volume). Multi-stage `Dockerfile` (gradle build -> temurin JRE alpine). For many services use one shared compose network instead of `host.docker.internal`.

## Code style

- Junior-readable: plain methods, early returns, no streams where a loop is clearer, no reflection, no generic frameworks, no "for later" abstractions.
- Every fixed value set is an enum; repeated literals become constants.
- No comments unless the task asks for them or the why is not obvious (then one line, the owner's style, no em dashes).
- Imports ordered, no wildcard imports, no unused code.
- Tests are part of every change (`ms-testing`), JaCoCo line coverage >= 90 % is enforced by `./gradlew check`.
