---
name: ms-inter-service
description: Synchronous service-to-service calls with OpenFeign - client package layout, per-client config (not @Configuration), ErrorDecoder status mapping, FallbackFactory, Resilience4j circuit breaker, timeouts, header relay (Authorization, X-Request-Id, Accept-Language), user token vs service token, definitive vs unknown outcome. Load before adding or changing any Feign client or code that reacts to a remote error.
---

# Calling another service (OpenFeign)

A service never reads another service's database. It calls the owner's API. The owner checks ownership and business rules; the caller trusts the answer.

## Layout (one sub-package per remote service)

```
client/
  common/HeaderRelayInterceptor.java      shared by internal clients only
  <remote>/<Remote>Client.java            @FeignClient interface
  <remote>/<Remote>ClientConfig.java      beans for THIS client, no @Configuration
  <remote>/<Remote>ErrorDecoder.java
  <remote>/<Remote>ClientFallbackFactory.java
  <remote>/dto/*.java                     plain records, the remote contract
```

- `@FeignClient(name = "<remote>-ms", url = "${<remote>-service.url}", configuration = <Remote>ClientConfig.class, fallbackFactory = ...)`.
- `<Remote>ClientConfig` has no `@Configuration`: otherwise its interceptor and decoder become global and a third-party client would receive our user's JWT.
- Config beans: `RequestInterceptor` (HeaderRelayInterceptor), `ErrorDecoder`, `Logger.Level.BASIC` (+ `logging.level.<pkg>.<Remote>Client: DEBUG`). BASIC never logs headers or bodies.
- Remote DTOs are records without validation or `@Schema`; enums the contract uses are copied into the caller's `enums` package.
- `@EnableFeignClients` on the application class.

## Headers

`HeaderRelayInterceptor`:
- `Authorization`: copied from the current request, **unless the template already has one** (service token set explicitly).
- `X-Request-Id`: MDC `requestId`, else incoming header, else new UUID. The callee logs it, so one request is traceable across services. Background jobs put a fresh id in MDC per item.
- `Accept-Language`: from `LocaleContextHolder`, so remote messages come back in the caller's language.

Which token:
- **User token** (relayed): reads where the owner must check "does this belong to the caller" (`GET /by-number/{n}`).
- **Service token** (`ServiceTokenProvider.bearer()`, explicit `@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization` parameter): internal writes (debit, reverse) and everything a background job does (no user there).
- `LoggingAspect` masks a parameter named `authorization`.

## ErrorDecoder mapping (caller's own exceptions + caller's own ErrorCodes)

| remote | caller exception | caller code (prefix = caller service) |
|---|---|---|
| 400 | BadRequestException | `<SVC>-605 <REMOTE>_REQUEST_REJECTED` |
| 401 | UnauthorizedException | `<SVC>-601` |
| 403 | ForbiddenException | `<SVC>-602` |
| 404 | `<Remote>NotFoundException` | `<SVC>-600` |
| 409 | ConflictException | `<SVC>-607` |
| other 4xx, 5xx | `<Remote>ServiceUnavailableException` | `<SVC>-603` (503) |
| no connection (RetryableException) | fallback / handler | `<SVC>-604` (503) |
| circuit open | fallback | `<SVC>-606` (503) |

- The remote JSON `message` is read and passed through (`BaseException(ErrorCode, String remoteMessage)`); `GlobalExceptionHandler` prefers it, so the user sees the owner's localized text.
- The exceptions take the ErrorCode as a parameter; never hard-wire a generic exception to one remote service.
- Codes always carry the CALLER's prefix (`PAY-6xx` inside payment-ms), never the remote's.

## Resilience4j

```yaml
spring.cloud.openfeign:
  circuitbreaker: { enabled: true, group.enabled: true }
  client.config.<remote>-ms: { connect-timeout: 3000, read-timeout: 3000 }   # ms ints, Feign does not take Duration
spring.cloud.circuitbreaker.resilience4j: { disable-thread-pool: true, disable-time-limiter: true }
resilience4j.circuitbreaker.configs.<remote>-ms:
  sliding-window-size: 10
  minimum-number-of-calls: 5
  failure-rate-threshold: 50
  wait-duration-in-open-state: 10s
  ignore-exceptions: [ every 4xx exception the decoder produces ]
```

- 4xx are business answers and must not open the circuit; listed in `ignore-exceptions`.
- `FallbackFactory`: a `BaseException` is rethrown unchanged (keeps 400/404 semantics); `CallNotPermittedException` -> circuit open code; `RetryableException` -> unreachable code; anything else -> service error code. Thread pool and time limiter are disabled so exceptions are not wrapped.
- Spring Cloud OpenFeign creates **one breaker per client method** (`AccountClientdebitStringStringDebitRequest`, ...); `group.enabled: true` only makes all of them read the shared `configs.<remote>-ms` settings. A failing reverse in a job therefore does not block user lookups or new debits.
- Prove the config is applied with an integration test (enough 4xx stays CLOSED, enough 5xx opens it and the next call gets the circuit-open code, other methods' breakers stay CLOSED): `AccountCircuitBreakerIntegrationTest`.

## Definitive vs unknown outcome (writes)

After a remote **write** only these answers prove "nothing happened": 400 and 404 from the owner's business rules. Everything else, including timeouts, 5xx, 401/403 and circuit open, means "unknown": keep the local row PENDING and let the retry job resolve it with the same reference (see `ms-idempotency-saga`). Reads can simply fail with the mapped status.

## Tests

- `<Remote>ErrorDecoderTest`: every status row of the table, remote message passthrough, empty/invalid body.
- WireMock integration (`IntegrationTestBase` starts a `WireMockServer` on a dynamic port, `@DynamicPropertySource` sets `<remote>-service.url`, `resetAll()` + reset every circuit breaker `@BeforeEach`): verify which token each call carried (decode it with the app `JwtDecoder`), the body (`reference`), `X-Request-Id`, and fixed-delay > read-timeout for the timeout path.
