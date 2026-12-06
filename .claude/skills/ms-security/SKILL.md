---
name: ms-security
description: Security standard for the microservices - one issuer service (jjwt, HS256) and resource-server services (spring-boot-starter-oauth2-resource-server), AuthUser principal, roles USER/ADMIN/SERVICE, service tokens for internal calls, URL rule order, 401/403 JSON through HandlerExceptionResolver, MDC userId, Swagger bearer, pitfalls and the upgrade path to an auth server. Load before writing or reviewing any security, token, login or authorization code.
---

# Security (JWT across services)

## Roles of the services

| service kind | how it handles JWT | reference |
|---|---|---|
| issuer (the service with users, e.g. account-ms) | `JwtService` with jjwt issues and parses; custom `JwtAuthenticationFilter` (OncePerRequestFilter) | `account-ms/.../security/` |
| every other service (resource server) | `oauth2ResourceServer(jwt)` with `NimbusJwtDecoder.withSecretKey(key).macAlgorithm(HS256)` and `JwtAuthUserConverter` | `payment-ms/.../security/` |

New services are resource servers. Do not copy the custom filter into them.

## Token

- Claims: `sub` (email, or service name for service tokens), `userId` (absent for SERVICE), `role` (`USER | ADMIN | SERVICE`), `iat`, `exp`.
- Algorithm written explicitly on both sides: `Jwts.SIG.HS256` / `MacAlgorithm.HS256`. Never let a library infer it from the key length.
- `JWT_SECRET`: base64, at least 32 bytes, same value in every service (`.env`, never in tracked files). The key is built once (`SecretKeySpec(Base64.decode(secret), "HmacSHA256")` / `Keys.hmacShaKeyFor`).
- Principal is `AuthUser(Long id, String email, Role role)`; controllers take `@Parameter(hidden = true) @AuthenticationPrincipal AuthUser authUser`.
- Authorities are `"ROLE_" + role.name()`; `hasRole(Role.X.name())` checks `ROLE_X`.

## Service tokens

- `ServiceTokenProvider.bearer()` in the calling service: `NimbusJwtEncoder(new ImmutableSecret<>(key))`, `sub = ${spring.application.name}`, `role = SERVICE`, lifetime `jwt.service-token-expiration` (5m), no `userId`.
- Used for internal writes and for everything a background job calls. User-facing reads that need ownership use the relayed user token.
- Limit (accepted for now): with a shared HS256 secret every service can mint any token. Upgrade path for a bigger system: an auth server (Keycloak / Spring Authorization Server), RS256 + JWKS (`withJwkSetUri`), OAuth2 client credentials for service tokens; only the auth server holds a private key.

## URL rules (order matters, most specific first)

```java
.requestMatchers(PUBLIC_PATHS).permitAll()                                   // swagger, /v3/api-docs, /error, issuer: /api/auth/**
.requestMatchers("/api/users").hasRole(Role.ADMIN.name())                    // admin-only examples
.requestMatchers(HttpMethod.POST, "/api/<res>/*/<internal-op>").hasRole(Role.SERVICE.name())
.requestMatchers("/api/**").hasAnyRole(Role.USER.name(), Role.ADMIN.name())  // a SERVICE token cannot use user endpoints
.anyRequest().authenticated()
```

Stateless, CSRF / formLogin / httpBasic disabled. Ownership (USER sees only own data, ADMIN all) is checked in the service of the owning microservice; in other services the owner id is stored on the row (`user_id`) and filtered on (`USER` -> filter by id, `ADMIN` -> no filter; a foreign row is reported as 404 by default, so existence does not leak; use 403 only when the spec asks for it, as account-ms does for foreign accounts (ACC-401, original task)).

## Errors from the security layer

- `RestAuthenticationEntryPoint` (401) and `RestAccessDeniedHandler` (403) call `@Qualifier("handlerExceptionResolver") HandlerExceptionResolver.resolveException(...)` with an `UnauthorizedException` / `ForbiddenException`, so `GlobalExceptionHandler` writes the normal `ErrorResponse`.
- Codes: AUTH-200 not signed in, AUTH-202 expired (issuer only; the resource server reports expired as AUTH-203), AUTH-203 invalid, AUTH-204 access denied.
- Resource server: an unknown `role` claim throws `InvalidBearerTokenException` inside the converter (an exception that is not an `AuthenticationException` would become 500).
- Filter errors happen before the DispatcherServlet: the locale must be resolved from the request with the `LocaleResolver` bean (already done in `GlobalExceptionHandler.build`).
- An `AccessDeniedException` advice handler is only needed when `@EnableMethodSecurity` + `@PreAuthorize` are used. Without method security it is dead code.
- jjwt: `ExpiredJwtException` extends `JwtException`, catch it first.

## Filters and MDC

- A `@Component` filter is also auto-registered as a servlet filter: disable that with `FilterRegistrationBean.setEnabled(false)`, or it runs twice.
- MDC `userId` is put where authentication is established and removed in the same filter's `finally`: issuer `JwtAuthenticationFilter`, resource servers `UserMdcFilter` added after `BearerTokenAuthenticationFilter`. Never set MDC inside a converter.
- `JwtAuthUserConverter` is created with `new` inside `SecurityConfig`, not a `@Component` (Spring MVC would also register it as a request-parameter converter).
- Log pattern: `[user:%X{userId:-anonymous}]`.

## Never

- Password or token in a log, a response `toString()`, an exception message or MDC. Request/response records holding secrets override `toString()` with `LoggingAspect.MASK`; `LoggingAspect` masks `password`, `accessToken`, `authorization` parameters.
- Password or email in claims beyond `sub`.
- `Authorization` relayed to a third-party client (per-client Feign config, see `ms-inter-service`).

## Swagger

`bearerAuth` HTTP bearer JWT scheme (description from `api.security.bearer`) + global `SecurityRequirement`. Public endpoints get `@SecurityRequirements()`; `OpenApiConfig` adds AUTH-200/202/203 automatically to protected operations.

## Tests

- Feature: no token 401 AUTH-200, garbage token 401 AUTH-203, wrong role 403 AUTH-204, SERVICE token on a user endpoint 403, USER on an internal endpoint 403, foreign row 404 (or the spec's 403).
- Unit: converter (USER with `userId`, SERVICE without, unknown role), entry point, access denied handler, service token decodes with the app `JwtDecoder` (role SERVICE, sub = app name, lifetime).
- Tokens in tests are real JWTs signed with the test secret from `application-test.yml` (`IntegrationTestBase.token(role, userId)` / `FeatureTestBase.serviceToken()`).
