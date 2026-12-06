---
name: run-and-verify-ms
description: How to build, test, start and exercise the microservices locally - gradle check per service, docker compose per service (db + app), rebuilding one service without losing data, getting user and service tokens, curl with Idempotency-Key, psql into each service database, following one request across services by X-Request-Id, secret-leak grep, report format. Load when you need to compile, run, reproduce a bug, or walk a spec's verification checklist.
---

# Run and verify the services

Every service is its own Gradle project with its own `docker-compose.yml` (Postgres + app). The service catalog (ports, databases, prefixes) is in the root `CLAUDE.md`.

## 1. Build and test (per touched service)

```bash
cd <repo>/<service>
./gradlew compileJava -q                 # compile errors only, read the FIRST error
./gradlew check                          # all tests + JaCoCo >= 90 %
./gradlew test --tests '*PaymentServiceTest'   # one class while iterating
```

Testcontainers needs Docker running. Report: `build/reports/tests/test/index.html`, coverage `build/reports/jacoco/test/html/index.html`.

## 2. Containers

```bash
cd <repo>/<service>
docker compose up -d --build <service>   # rebuild only the app, the db container and volume stay
docker compose ps
docker compose logs -f --since 5m <service>
```

- Start the issuer service first (others call it for tokens and data).
- **Never** `docker compose down -v` or `docker volume rm` without the user asking: it deletes the data.
- `.env` is copied from `.env.example`; `JWT_SECRET` must be the same in all services. Never print `.env` or a secret; check with `grep -c JWT_SECRET .env`.
- Startup failure: read `APPLICATION FAILED TO START` and the first `Caused by:`. Usual causes: Liquibase checksum (an applied changeset was edited: fix forward instead), `ddl-auto: validate` mismatch, missing env var.
- Running from the IDE / `./gradlew bootRun` instead of compose: stop the service container first (same port).

## 3. Tokens

```bash
A=http://localhost:8081   # issuer
USER_TOKEN=$(curl -s -X POST $A/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"<seed email>","password":"<seed password>"}' | jq -r .accessToken)
```

Seed users and the dev password are in the issuer's `SeedData` test class (dev context only). A SERVICE token is never fetched over HTTP: for a manual check of a SERVICE-only endpoint, mint one in the scratchpad with the secret read from `.env` inside the script (never echo it) and delete the file afterwards.

## 4. Calls

```bash
P=http://localhost:8082
curl -s -i -X POST $P/api/payments \
  -H "Authorization: Bearer $USER_TOKEN" -H 'Content-Type: application/json' \
  -H "Idempotency-Key: $(uuidgen)" -H 'Accept-Language: en' -H 'X-Request-Id: e2e-001' \
  -d '{...}'
```

- Same key + same body again: same status and body, header `Idempotent-Replayed: true`.
- Same key + other body: 422 GEN-114.
- Check every error body: `status`, `code`, `message` in the requested language, `requestId`.

## 5. Databases

```bash
docker exec -it <svc>-db psql -U postgres -d <svc>db -c "select id, status, reference from payments order by id desc limit 5;"
```

Never change data by hand to make a test pass; if a manual fix is needed (stuck row), ask the user first.

## 6. One request across services

```bash
for s in account-ms payment-ms; do docker logs $s 2>&1 | grep 'e2e-001'; done
```

Jobs use a fresh request id per item; grep by the payment id / reference for job runs.

## 7. Security checks on logs

```bash
docker logs <service> 2>&1 | grep -Ei 'bearer [a-z0-9]|eyJ[a-zA-Z0-9_-]{10,}|"password"' && echo LEAK || echo clean
```

## 8. Report format

Per checklist item: number, short command, expected, actual, PASS/FAIL. For a FAIL: the response body and the relevant log lines only. At the end: test data left behind (ids, balances changed) and containers rebuilt.
