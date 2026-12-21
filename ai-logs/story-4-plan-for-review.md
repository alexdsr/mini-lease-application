# Story 4 plan: Submit use case and API

## Files (all new, unless marked)
- `lease/service/LeaseApplicationService.java`: `submit(key, command)` and `findByKey(key)`; returns `SubmitOutcome(application, created)`.
- `lease/web/LeaseApplicationController.java`: `POST /api/applications` (201 new / 200 replay), `GET /api/applications/by-key/{key}` (200 / 404).
- `lease/web/SubmitApplicationRequest.java`: record with Bean Validation (`@NotBlank`, `@Size` matching column lengths, `@Email`, `@Pattern` Tax ID, `@Min(500) @Max(50000)` on `Integer amountUsd`); `toString()` masked.
- `lease/web/ApplicationResponse.java`: fields from PLAN §3, only `taxIdMasked`.
- `lease/web/GlobalExceptionHandler.java`: `{errors:[{field,message}]}`, no rejected values; missing/non-UUID `Idempotency-Key` → 400; malformed JSON → generic message; 404 for unknown key.
- `application.yml` (edit): `spring.jackson.deserialization.accept-float-as-int: false`; `spring.datasource.hikari.data-source-properties.logServerErrorDetail: false`.

## Submit flow (no `@Transactional` anywhere in the service)
1. Controller validates body and key, builds domain values (`TaxId`, `LeaseAmount`).
2. `repository.insertIfAbsent(...)`: its own short transaction; it already sets PROCESSING and `bureau_attempts = 1`.
3. Empty → replay: load by key, return it with 200. No bureau call (also when still PROCESSING).
4. New id → `bureauClient.check(taxId)` outside any transaction.
5. `Success` → `DecisionPolicy.decide`; `Unavailable` → `DecisionPolicy.bureauUnavailable`.
6. `finalizeIfProcessing(...)` (own short transaction; `decidedAt` only for APPROVED/DECLINED), re-read, return 201.

## Amount decimals
- With `accept-float-as-int` off, `1200.50` fails deserialization; the handler maps that error on `amountUsd` to the field message "Enter a whole dollar amount". Other parse errors get a generic message.

## Tests (integration, Testcontainers, real mock over HTTP in forced mode)
- `SubmitApplicationIntegrationTest`: SUCCESS → 201, decision/score/reason, calls +1 · FAIL → 201 Pending, no score, `decidedAt` null · SLOW → 201 Pending in < 2.5 s · same key twice → same id, 201 then 200, calls +1, one row · two threads + latch, same key → calls +1, one row · by-key 200/404.
- `SubmitValidationIntegrationTest`: invalid Tax ID → 400, value not in body · `1200.50` → 400 whole-dollar message · 499 / 50,001 → 400 · missing / bad key → 400 · malformed JSON → generic 400.
- `TaxIdLoggingIntegrationTest` (`OutputCaptureExtension`): invalid Tax ID, FAIL-mode submit, and a forced DB constraint violation; full Tax ID absent from captured output.
- Run `./test.sh` and report.

## Questions for you
- CLAUDE.md lists a separate "transactional steps bean". Each step is already one guarded statement with its own transaction on the repository, so I plan to skip that bean. OK, or do you want it anyway?
- How to force the constraint violation in the log test: insert a row straight through the repository with an amount the CHECK rejects (bypassing the API). OK?

## Commits (yours)
- `[ai] feat(api): add submit endpoint with idempotency and validation` · `[ai] test: add pending-fallback, duplicate and concurrent submission tests` · `[ai] feat(security): mask Tax ID in DTOs and error handling, add log-capture test`
