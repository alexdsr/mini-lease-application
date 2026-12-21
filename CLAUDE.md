# CLAUDE.md

Guidance for Claude Code working in this repository. Read this file and `docs/PLAN.md` before every task.

## Project

Clicklease take-home: **Mini Lease Application**. A business owner applies for an equipment lease, the app calls a mocked credit bureau, decides, and saves the result. The PRD (docs/PRD.pdf, kept locally and not committed to git) is the source of truth; docs/PLAN.md holds the approved requirements analysis, architecture, decisions, and stories. Check the PRD whenever a requirement is unclear or a decision isn't covered by the plan.

**Reviewers grade the AI workflow as heavily as the code.** Small steps, explicit plans, readable diffs.

## How to work with me

1. **Plan first.** For every story, propose a short plan (files to touch, approach, tests) and **wait for my approval** before writing code.
2. **One story at a time.** Implement only the story I name. Don't start the next one.
3. **Don't add dependencies** beyond the approved list below without asking.
4. **Don't commit.** I review the diff and commit myself.
5. **Run the tests** (`./test.sh`) after each change and report the result honestly, including failures.
6. If something in the PRD or plan is unclear or conflicts, **stop and ask**. Don't guess silently.
7. Keep it small. No features, layers, or abstractions that aren't in the plan.

## Stack (pinned)

| Item | Version |
|---|---|
| Java | 17 |
| Spring Boot | 3.5.16 (Maven, with `./mvnw` wrapper) |
| Database | PostgreSQL 18 (`postgres:18` image, also used by Testcontainers) |
| Migrations | Flyway (needs `flyway-database-postgresql` alongside `flyway-core`) |
| Frontend | React + Vite, React Router, Vitest |
| Node | 26.15.1 (Docker build stage `node:26.15.1`) |
| Packaging | Docker Compose: one `app` container (Spring serves the built React app) + `db` |

Base package: `com.clicklease.leasedemoapp`

## Approved dependencies

- **Backend:** `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `flyway-core`, `flyway-database-postgresql`, `postgresql` (runtime).
- **Backend test:** `spring-boot-starter-test`, `spring-boot-testcontainers`, `org.testcontainers:postgresql`, `org.testcontainers:junit-jupiter`.
- **Frontend:** `react`, `react-dom`, `react-router`, `vite`, `@vitejs/plugin-react`, `vitest`.

Nothing else (no Lombok, no Resilience4j, no WireMock, no UI kits, no testing-library) unless I approve it.

## Layout

```
backend/src/main/java/com/clicklease/leasedemoapp/
  lease/domain/        LeaseApplication (aggregate, JPA entity), TaxId, LeaseAmount,
                       CreditScore, ApplicationStatus, Decision, DecisionPolicy
  lease/service/       LeaseApplicationService (submit, retry, list, get), no @Transactional
  lease/bureau/        CreditBureauClient (port), CreditCheckResult, HttpCreditBureauClient (adapter)
  lease/persistence/   LeaseApplicationRepository
  lease/web/           controllers, request/response DTOs, GlobalExceptionHandler
  mockbureau/          mock vendor controller, scorer, call counter, mode
backend/src/main/resources/db/migration/   Flyway scripts
frontend/src/          pages (Apply, Applications, Detail), api client, validation, canRetry
Dockerfile, docker-compose.yml, test.sh, README.md, PROCESS.md, docs/PLAN.md, ai-logs/
```

## Non-negotiable rules

### Duplicate bureau calls (every call costs $1.50)
- Submit: claim with `INSERT ... ON CONFLICT (idempotency_key) DO NOTHING RETURNING id`. Only the request that inserted the row calls the bureau. A replay returns the existing record (HTTP 200) with **no bureau call**.
- Retry: claim with a conditional `UPDATE ... SET status='PROCESSING' WHERE id=? AND (status='PENDING' OR (status='PROCESSING' AND updated_at < now() - interval '30 seconds'))`. 0 rows → HTTP 409, no call.
- **Never** use check-then-insert. **Never** rely on the frontend alone.
- **No automatic retries** of the bureau. Ever.

### Transactions
- **Never** put `@Transactional` around the bureau call. Flow is: short transaction (claim, `bureau_attempts += 1`) → bureau call with **no transaction** → short transaction (`UPDATE ... WHERE id=? AND status='PROCESSING'`).
- The service has no `@Transactional`. Each repository write (`insertIfAbsent`, `claimForRetry`, `finalizeIfProcessing`) is its own short transaction; the bureau call happens between them. A test asserts no transaction is active during the call.

### Timeout and failure
- The HTTP adapter enforces a **2-second overall deadline** and must be proven by a timing test, not just configuration.
- The adapter **never throws** to the service. Timeouts, connection errors, 5xx, malformed bodies, and out-of-range scores all become `CreditCheckResult.Unavailable(reason)`.
- Unavailable → status `PENDING`, no score, `decided_at` null.

### Sensitive data (Tax ID)
- The full Tax ID must **never** appear in logs, exception messages, error responses, API responses, URLs, or browser storage.
- `TaxId.toString()` and the request DTO's `toString()` return the masked form `**-***NNNN`. Java records print all fields by default; override it.
- `GlobalExceptionHandler` returns `{ "errors": [ { "field", "message" } ] }` with **no rejected values**; malformed JSON gets a generic message.
- Response DTOs expose only `taxIdMasked`. The full value is used only by the bureau adapter.
- Tax ID travels only in POST bodies. Hibernate SQL / bind-parameter logging stays off.
- The full Tax ID is stored in the DB in plain text (needed for Retry). This is a documented decision.

### Domain rules
- Amount: whole dollars, integer, 500 to 50,000 inclusive. Reject decimals ("Enter a whole dollar amount"); never round.
- Tax ID: `^\d{2}-\d{7}$`. Score: 300–850.
- Decision: score ≥ 650 and amount ≤ 25,000 → APPROVED; score ≥ 700 and amount > 25,000 → APPROVED; otherwise DECLINED; bureau unavailable → PENDING.
- Statuses: `PROCESSING` (internal, shown as "Processing…"), `APPROVED`, `DECLINED`, `PENDING`.
- Reason strings (never include the Tax ID):
  - `Approved: credit score {s} meets the 650 minimum for amounts up to $25,000.`
  - `Approved: credit score {s} meets the 700 minimum for amounts over $25,000.`
  - `Declined: credit score {s} is below the 650 minimum for amounts up to $25,000.`
  - `Declined: credit score {s} is below the 700 minimum for amounts over $25,000.`
  - `Pending: the credit bureau did not respond within 2 seconds. Use Retry decision.`
  - `Pending: the credit bureau returned an error. Use Retry decision.`

### Mock bureau
- `POST /mock-bureau/credit-score` → `{ "score": n }`. Score = SHA-256 of the Tax ID digits mapped to 300–850 (deterministic).
- Random delay 200 ms–3 s; ~20% failures, split between HTTP 500 and a hang bounded at 5 s.
- Thread-safe call counter (`AtomicLong`); `GET /mock-bureau/stats` → `{ "calls", "costUsd" }`. Resets on restart (documented).
- `PUT /mock-bureau/mode` with `RANDOM | FAIL | SLOW | SUCCESS`. **Always enabled**, documented as demo-only.
- Randomness and delays are injectable so tests are deterministic.

## Testing

- `./test.sh` runs `./mvnw test` (backend) then `npm test` (frontend) and stops on the first failure.
- Integration tests use Testcontainers with `postgres:18` and call the **real mock over HTTP** in a forced mode.
- No test may depend on real randomness or long real sleeps (set `updated_at` back instead of waiting 30 s).
- Concurrency tests start threads together with a latch and assert on the mock's call counter.
- Frontend: Vitest on pure functions only (`validate()`, `canRetry(status)`).

## Commits (I make them)

- Format: `type(scope): message`, prefixed `[ai]` when the change is mostly AI-generated.
- Example: `[ai] feat(domain): add value objects and decision policy with boundary tests`.
