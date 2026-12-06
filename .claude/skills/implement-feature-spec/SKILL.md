---
name: implement-feature-spec
description: Orchestration playbook for implementing a task spec or feature across one or more microservices with the agent team (java-architect, java-explorer, java-database, java-auth, java-feature, java-test, java-debug, java-code-reviewer). Use when the user says "implement this md", "bu tapsirigi implement et", points at a spec under docs/, or asks for any change bigger than a one-file fix.
---

# Implement a feature with the agent team

The main session is the orchestrator. It reads the spec, gets a design doc written, splits the work by agent ownership, checks every result and reports. It does not write feature code itself.

## Team

| Agent | Use for | Writes |
|---|---|---|
| `java-architect` | design doc for a spec: services touched, data, API, error codes, saga/idempotency decisions, test plan, split by agent | `docs/features/<Name>.md` only |
| `java-explorer` | map existing code a part will touch, conventions, call sites, differences between services | nothing |
| `java-database` | entities, Liquibase changesets, repositories, repository tests | code + tests |
| `java-auth` | security config, tokens, filters, URL rules, ownership, service tokens, security tests | code + tests |
| `java-feature` | controllers, services, DTOs, mappers, validation, ErrorCode + 3 bundles, OpenAPI, Feign clients, jobs, config, Docker, their tests | code + tests |
| `java-test` | missing test coverage, `./gradlew check`, live e2e with docker compose | tests only |
| `java-debug` | compile errors, startup failures, failing tests, wrong responses: root cause + minimal fix | fix only |
| `java-code-reviewer` | review the diff against spec, design doc and skills; money-safety checklist | nothing |

## Steps

1. **Read the spec fully.** List its parts, exact names (tables, codes, keys), recommended order, acceptance checklist. Bonus items are required. Process-only items (branches, PRs, screenshots) are skipped unless asked; say so at the end.
2. **Explore once.** One `java-explorer` run over everything the spec touches (in every service involved). Keep the summary and pass the relevant parts on.
3. **Design doc.** `java-architect` writes `docs/features/<Name>.md`: problem, decisions (with the rejected alternative in one line), per-service changes, data/changesets, API and status codes, ErrorCodes per prefix, saga steps and compensations, idempotency, test plan, agent split, what is deliberately not done. For a small change (one service, no new table, no remote call) skip this step and put the split in the agent prompts. Show the user the decisions when one of them is theirs to make.
4. **Implement in dependency order**: database -> auth -> feature, per service. Run agents in parallel only when they touch different files (different services are fine). Each prompt contains: the spec and design-doc paths and sections it owns, the files it may change, exact names, what other agents already did, which skills to load (`ms-conventions` always; plus `ms-security`, `ms-inter-service`, `ms-idempotency-saga`, `ms-testing`, `user-facing-messages` as relevant), and "tests for your change are part of the task".
5. **Build after each step.** `./gradlew check` in each touched service. Any failure goes to `java-debug` with the exact output.
6. **Shared code stays identical.** If a change touched a shared package (`idempotency/`, `logging/`, `exception/`, security base classes), apply it to every service and `diff` the copies.
7. **Verify.** `java-test`: coverage gaps, then for cross-service or money flows a live e2e run (`run-and-verify-ms`). FAILs go to `java-debug`.
8. **Review.** `java-code-reviewer` on the final diff. Fix findings that break the spec, a skill rule, correctness or money safety, through the agent that owns the file; re-run step 5.
9. **Update the standards** when the work produced a new rule or pattern: the matching skill, the service catalog in `CLAUDE.md`, the service README.
10. **Report** to the user: per spec part what was done, test counts and coverage, checklist PASS/FAIL, what was skipped and why, manual steps left (env vars, data), known limits.

## Rules for every agent prompt

- Stay inside the spec and the design doc. No extra endpoints, options or refactors; architecture standards from the skills are not "extra".
- Junior-readable code, enums for value sets, constants for repeated names, no comments unless asked.
- Never print secrets, never delete docker volumes, never commit unless the user asks.
