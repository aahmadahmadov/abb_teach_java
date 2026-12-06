---
name: ms-testing
description: Testing standard for every microservice - unit (Mockito), repository (@DataJpaTest + Testcontainers), integration (WireMock for remote services), feature (@SpringBootTest + MockMvc + Testcontainers), job tests, token helpers, what every assertion checks (status + ErrorCode + localized text), method naming, JaCoCo 90 % gate, live end-to-end with docker compose. Load before writing or reviewing any test, and before declaring a change done.
---

# Testing

Tests are part of every change. A change is done when `./gradlew check` is green (tests + JaCoCo line coverage >= 90 %) in every touched service, and, for cross-service or money flows, a live e2e run passed.

## Layers

| layer | where | tools | covers |
|---|---|---|---|
| unit | same package as the class | JUnit 5, Mockito (`@ExtendWith(MockitoExtension.class)`), AssertJ | services, validators, mappers (`Mappers.getMapper`), aspects, filters, converters, ErrorDecoder, FallbackFactory, job classes, `GlobalExceptionHandler` |
| repository | `repository/` | `@DataJpaTest` + `@AutoConfigureTestDatabase(replace = NONE)` + `@Import(TestcontainersConfig.class)` | custom queries, locks, unique/check constraints, Liquibase actually runs |
| integration | `integration/` | `@SpringBootTest` + WireMock (`IntegrationTestBase`) | Feign calls: token used, body, headers, error mapping, timeout, circuit breaker; jobs end to end against WireMock |
| feature | `feature/` (or `integration/*FeatureTest`) | `@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Import(TestcontainersConfig.class)` | every endpoint: happy path, validation, 401/403/404, ownership, idempotency, OpenAPI document |
| bundles | `config/MessageBundlesTest` | plain JUnit | every key in all three languages, no empty value, every `ErrorCode.messageKey` exists |

`TestcontainersConfig`: `@TestConfiguration(proxyBeanMethods = false)` with `@Bean @ServiceConnection PostgreSQLContainer("postgres:16")`. Seed data comes from the `dev` Liquibase context (set in Gradle `test`); `SeedData` holds its ids, emails, account numbers; `TestData` builds objects for unit tests.

## Assertions

- An error assertion checks **status + `$.code` + `$.message`**; the message is read from `MessageSource` with the request locale, never hard-coded text.
- At least one feature test per area sends `Accept-Language: en` and `ru`.
- DB side effects are checked through the repository (row count, status, balance, ledger rows), not only the response.
- Money: `isEqualByComparingTo` for `BigDecimal`.
- Logs: when a rule says "log ERROR" or "never log X", capture with `OutputCaptureExtension` (or a `ListAppender`) and assert.

## Tokens in tests

- Real JWTs signed with the test secret from `src/test/resources/application-test.yml`.
- Issuer service: `login(email)` through the API and `serviceToken()` built with jjwt in `FeatureTestBase`.
- Resource server: `IntegrationTestBase.token(role, userId)`, `userToken(id)`, `adminToken()`, `serviceToken()`.
- Remote calls: decode the `Authorization` WireMock received with the application `JwtDecoder` and assert role and subject.

## Remote services (WireMock)

- One static `WireMockServer(options().dynamicPort())` per remote service in `IntegrationTestBase`, URL via `@DynamicPropertySource`, `resetAll()` and every circuit breaker reset in `@BeforeEach`.
- Stub helpers per remote endpoint (`stubDebit(response)`, `stubReverse(response)`).
- Cover: success, each mapped 4xx, 5xx, empty body, timeout (`withFixedDelay` > read timeout), connection refused, circuit open, header relay (`X-Request-Id`, `Accept-Language`), the same `reference` on retry.

## Jobs

- `scheduling.enabled: false` in tests; call the job method directly.
- Create the state with the repository (age via an update of `created_at`), run, assert the new status and the remote calls (count, token, reference).
- Races: simulate with `@Version` (load, change elsewhere, save stale -> `ObjectOptimisticLockingFailureException`).

## Naming

- Class `<ClassUnderTest>Test`, feature `<Area>FeatureTest`, integration `<Area>IntegrationTest`.
- Method `method_condition_expectedResult`, e.g. `debit_closedReference_returnsConflict`, `create_sameKeySameBody_replaysWithoutSecondDebit`.
- No `@DisplayName`: the method name is the description. One behaviour per test; arrange / act / assert separated by a blank line.

## Coverage gate

```groovy
jacocoTestCoverageVerification { violationRules { rule { limit { counter = 'LINE'; value = 'COVEREDRATIO'; minimum = 0.90 } } } }
tasks.named('check') { dependsOn jacocoTestCoverageVerification }
```

Never raise coverage with tests that assert nothing; cover branches that carry a rule.

## Live end-to-end (cross-service and money flows)

Run after the unit/feature suites are green, with the real containers (see `run-and-verify-ms`):

1. Rebuild only the changed services (`docker compose up -d --build <svc>`), keep volumes.
2. Walk the spec checklist with curl: tokens from the issuer, every status code, replay with the same `Idempotency-Key`, `Idempotent-Replayed` header.
3. Check both databases with `psql` (balances, ledger rows, statuses) and grep both services' logs by `X-Request-Id`.
4. Failure paths: stop the remote service and call again (202 / 503), start it, wait for the retry job; let a PENDING age past `expire-after` and check compensation.
5. Grep logs for secrets and tokens (`grep -i "bearer \|password"` must find nothing).
6. Report PASS/FAIL per item; leftover test data is listed in the report.
