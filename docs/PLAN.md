# Mini Lease Application: Development Plan

Approved requirements, architecture, decisions, and stories for the Clicklease take-home. Built with Claude Code, one story at a time, plan-first.

---

## 1. Decisions log

| # | Decision | Rationale |
|---|---|---|
| D1 | Stack: Java 17, Spring Boot 3.5.16, Maven wrapper, React + Vite, React Router, Vitest, PostgreSQL 18, Node 26.15.1, Docker Compose | Familiar stack. Boot 3.5.16 is the final OSS 3.5.x release; chosen knowingly over 4.x to avoid migration noise in a short exercise. |
| D2 | Package `com.clicklease.leasedemoapp`; feature package `lease`, separate `mockbureau` | Clear boundaries between our app and the "vendor". |
| D3 | Amount is whole dollars only; 500 and 50,000 inclusive; decimals rejected, never rounded | Clean 25,000 / 25,001 boundary. |
| D4 | "Same submission" = same idempotency key (one UUID per form, kept in `sessionStorage` across refresh) | A new application with a known Tax ID is a new, paid submission. |
| D5 | No score caching by Tax ID | Keeps Retry honest; keeps demo failures real. |
| D6 | Internal `PROCESSING` status; shown in the UI as "Processing…" | Basis of the atomic claim. |
| D7 | 30-second stale window: a `PROCESSING` record older than 30 s can be claimed by Retry | Recovers from a crash mid-call without a job queue. |
| D8 | Reusing a key with a different body returns the original application | Simplest; documented. |
| D9 | Mock bureau is an endpoint in the same app, called over real HTTP | Real timeout behaviour, minimal setup. |
| D10 | `PUT /mock-bureau/mode` always enabled (demo-only) and a `bureau_attempts` column | Makes failures and costs visible in the video. |
| D11 | `GET /api/applications/by-key/{key}` for refresh recovery | Lets the UI recover without storing form data (no Tax ID in the browser). |
| D12 | Tax ID stored in plain text in the DB; masked everywhere it is displayed or logged, including the detail view and all API responses | Needed for Retry; fake data. Encryption is a documented production follow-up. |
| D13 | Retry only on `PENDING`; a failed retry stays Pending with refreshed reason and timestamp | PRD scope. |
| D14 | No automatic bureau retries | Each call costs $1.50; the PRD provides manual Retry. |
| D15 | No auth, no pagination, server-side status filter, fake DB credentials in compose | Take-home scope. |
| D16 | Tests: Testcontainers (`postgres:18`) for backend; Vitest for frontend pure functions; `./test.sh` runs everything | Same DB as production; one command. |
| D17 | Call counter is in memory and resets on restart | Documented; the per-application `bureau_attempts` column persists. |
| D18 | State changes go only through guarded native queries (`insertIfAbsent`, `claimForRetry`, `finalizeIfProcessing`); the entity is read-only | Deviation from the aggregate-owns-state-changes design, because the duplicate-call guarantees require conditional SQL on every write. |
| D19 | Email uses Bean Validation's `@Email`, which accepts addresses like `a@b` | Acceptable for this exercise. |

## 2. Requirements summary

**Functional**
- Form: business name, owner full name, email (valid), Tax ID (`XX-XXXXXXX`), equipment description, amount (500–50,000). Inline errors before submit; loading state; result (Approved / Declined / Pending) with reason.
- Mock bureau: deterministic score 300–850 per Tax ID; 200 ms–3 s delay; ~20% failures (error or timeout); call counter.
- App: 2 s timeout; failure or timeout → Pending; never call the bureau twice for the same submission.
- Decisions: score ≥ 650 and amount ≤ 25,000 → Approved; score ≥ 700 and amount > 25,000 → Approved; otherwise Declined; bureau failure → Pending.
- Persistence: every application with status, score, reason, timestamps; survives restart.
- Views: list (newest first, filter by status), detail, Retry on Pending.
- Tax ID masked (`**-***1234`) in logs, errors, list.
- Tests: boundaries; failure → Pending; duplicate submission → one call.

**Nonfunctional**
- App and tests each run with one command. UI never hangs. Tests are deterministic. Small commits tagged `[ai]` where AI-generated. Unedited AI logs.

## 3. Architecture

**Components**
- `lease.domain`: `LeaseApplication` (read-only JPA entity with value-object getters and a masked `toString()`; state changes go only through the guarded repository queries, see D18), value objects `TaxId`, `LeaseAmount`, `CreditScore`, `Decision`, enum `ApplicationStatus`, pure `DecisionPolicy`.
- `lease.bureau`: `CreditBureauClient` port returning `CreditCheckResult` (`Success(score)` | `Unavailable(reason)`); `HttpCreditBureauClient` adapter (anti-corruption layer, 2 s deadline, never throws).
- `lease.service`: `LeaseApplicationService` orchestrates submit, retry, list, get. No `@Transactional` in the service; each repository write is its own short transaction; the bureau call happens between them (verified by a test).
- `lease.persistence`: `LeaseApplicationRepository` with native atomic claim/finalize queries.
- `lease.web`: controllers, DTOs (masked), `GlobalExceptionHandler`.
- `mockbureau`: scorer, behaviour mode, call counter, controller.
- Frontend: Apply, Applications, Detail pages; API client; `validate()`; `canRetry()`.

**SOLID**: single-purpose classes (policy decides, adapter talks to vendor, service orchestrates, controller translates HTTP); the service depends on the `CreditBureauClient` interface (DIP), so the vendor or a fake can be swapped (OCP/LSP); small interfaces (ISP).

**Schema** (Flyway `V1__create_lease_application.sql`)

```sql
CREATE TABLE lease_application (
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    idempotency_key        UUID          NOT NULL UNIQUE,
    business_name          VARCHAR(200)  NOT NULL,
    owner_full_name        VARCHAR(200)  NOT NULL,
    email                  VARCHAR(254)  NOT NULL,
    tax_id                 CHAR(10)      NOT NULL,
    equipment_description  VARCHAR(1000) NOT NULL,
    amount_usd             INTEGER       NOT NULL CHECK (amount_usd BETWEEN 500 AND 50000),
    status                 VARCHAR(20)   NOT NULL
                           CHECK (status IN ('PROCESSING','APPROVED','DECLINED','PENDING')),
    credit_score           SMALLINT      CHECK (credit_score BETWEEN 300 AND 850),
    decision_reason        VARCHAR(500),
    bureau_attempts        INTEGER       NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    decided_at             TIMESTAMPTZ
);
CREATE INDEX idx_app_created ON lease_application (created_at DESC);
CREATE INDEX idx_app_status  ON lease_application (status, created_at DESC);
```

**REST API**

| Method & path | Purpose | Responses |
|---|---|---|
| `POST /api/applications` + header `Idempotency-Key: <uuid>` | Submit | 201 new · 200 replay · 400 validation / missing key |
| `GET /api/applications/by-key/{key}` | Refresh recovery | 200 · 404 |
| `GET /api/applications?status=` | List, newest first | 200 · 400 bad status |
| `GET /api/applications/{id}` | Detail | 200 · 404 |
| `POST /api/applications/{id}/retry` | Retry Pending | 200 · 409 · 404 |
| `POST /mock-bureau/credit-score` | Mock vendor | 200 `{score}` · 500 · hang (≤ 5 s) |
| `GET /mock-bureau/stats` | Cost meter | 200 `{calls, costUsd}` |
| `PUT /mock-bureau/mode` | `RANDOM`/`FAIL`/`SLOW`/`SUCCESS` | 204 |

Application response: `id, status, reason, creditScore, taxIdMasked, businessName, ownerFullName, email, equipmentDescription, amountUsd, bureauAttempts, createdAt, updatedAt, decidedAt`.
List item: `id, businessName, amountUsd, status, createdAt, taxIdMasked`.
Validation error: `{ "errors": [ { "field": "taxId", "message": "Use the format XX-XXXXXXX" } ] }` (no rejected values).

**Duplicate-call prevention**: UI (one key per form, button disabled, refresh → by-key lookup) → submit claim (`INSERT ... ON CONFLICT DO NOTHING RETURNING id`) → retry claim (conditional `UPDATE` with 30 s stale window). Guarantees live in the database; safe across threads and instances.

**Timeout and failure**: transaction 1 (claim, attempts + 1) → bureau call with no transaction, 2 s deadline → transaction 2 (`UPDATE ... WHERE status='PROCESSING'`). Adapter maps every failure to `Unavailable`. No auto-retry. Late responses ignored. Frontend aborts after ~5 s and polls by key every 500 ms for up to ~10 s.

**Sensitive data**: masked `toString()` on `TaxId` and request DTO; exception handler without rejected values; SQL logging off; masked response DTOs; Tax ID only in POST bodies; only the idempotency key in browser storage; log-capture test.

## 4. Stories

Commit format: `type(scope): message`, prefixed `[ai]` when mostly AI-generated.

### Story 0: Project skeleton, Docker, AI setup
- **Objective:** repo that builds and runs an empty app with one command; AI rules in place.
- **PRD:** run in one or two commands; commit AI setup files; small commits.
- **Tasks:** Spring Boot app in `backend/` (Maven wrapper, Java 17, Boot 3.5.16, approved deps); React + Vite + React Router + Vitest in `frontend/`; Vite dev proxy for `/api` and `/mock-bureau`; multi-stage `Dockerfile` (`node:26.15.1` → Maven/JDK 17 → JRE 17), React build copied into Spring static resources; `docker-compose.yml` with `postgres:18`, named volume, healthcheck, app `depends_on: condition: service_healthy`; `.env` for ports; `test.sh`; `.gitignore`; commit `CLAUDE.md` and `docs/PLAN.md`.
- **Depends on:** none.
- **Acceptance:** `docker compose up --build` serves the React placeholder at `http://localhost:8080`; `./test.sh` passes; data volume survives `down`/`up`.
- **Tests:** context loads (moves to Testcontainers in Story 2); a trivial Vitest test so `npm test` runs.
- **Risks:** slow image builds (cache dependency layers); port conflicts; `mvnw` line endings on Windows.
- **Commits:** `[ai] chore: scaffold Spring Boot and React apps` · `[ai] chore(docker): add multi-stage Dockerfile, compose and test script` · `docs: add CLAUDE.md and development plan`

### Story 1: Domain model and decision policy
- **Objective:** pure business rules, no Spring, no I/O.
- **PRD:** §3 decisions, §1 field rules, §5 masking, required test 1.
- **Tasks:** `TaxId` (format, `masked()`, masked `toString()`), `LeaseAmount` (int 500–50,000), `CreditScore` (300–850), `ApplicationStatus`, `Decision`, `DecisionPolicy.decide(score, amount)` and `bureauUnavailable(reason)`; fixed reason strings from `CLAUDE.md`.
- **Depends on:** 0.
- **Acceptance:** all boundary cases pass; invalid values throw domain exceptions without the full Tax ID; `String.valueOf(taxId)` is masked.
- **Tests (unit, parameterized):** (649, 10,000) Declined · (650, 10,000) Approved · (650, 25,000) Approved · (650, 25,001) Declined · (699, 25,001) Declined · (700, 25,001) Approved · (300, 500) · (850, 50,000); `TaxId` valid/invalid formats and masking; `LeaseAmount` 499/500/50,000/50,001.
- **Risks:** off-by-one (`>` vs `>=`); exception messages echoing input.
- **Commit:** `[ai] feat(domain): add value objects and decision policy with boundary tests`

### Story 2: Persistence
- **Objective:** durable schema and race-safe queries, tested on real Postgres.
- **PRD:** §4 save with status, score, reason, timestamps; survives restart; list and filter.
- **Tasks:** Flyway V1 (schema above); `LeaseApplication` entity with behaviour methods; repository: `insertIfAbsent` (`ON CONFLICT DO NOTHING RETURNING id`), `claimForRetry` (conditional `UPDATE`), `finalizeIfProcessing`, `findByIdempotencyKey`, list queries; Testcontainers base class (`postgres:18`, `@ServiceConnection`); `ddl-auto=validate`, SQL logging off; remove the DataSource/JPA/Flyway exclusions from the context-loads test.
- **Depends on:** 1.
- **Acceptance:** duplicate key → empty result and one row; `claimForRetry` returns 1 for PENDING, 0 for APPROVED, 0 for fresh PROCESSING, 1 for PROCESSING older than 30 s; list newest first; filter works; CHECK constraints reject amount 499 and score 900.
- **Tests (integration):** one per acceptance item.
- **Risks:** persistence-context staleness after native updates (re-read); time zones (`TIMESTAMPTZ` + `Instant`); Docker unavailable for Testcontainers (document).
- **Commits:** `[ai] feat(persistence): add Flyway schema and LeaseApplication aggregate` · `[ai] feat(persistence): add atomic insert and claim queries with tests`

### Story 3: Credit bureau (mock vendor + HTTP adapter)
- **Objective:** realistic, controllable vendor; adapter that turns every problem into `Unavailable`.
- **PRD:** §2 mock behaviours, 2 s limit, failure → Pending.
- **Tasks:** mock endpoint, SHA-256 scorer, injectable random/delay, ~20% failures (500 or hang ≤ 5 s), `AtomicLong` counter, stats and mode endpoints, masked logging; `CreditBureauClient` port, `CreditCheckResult`; `HttpCreditBureauClient` on `RestClient` with 2 s overall deadline and short connect timeout; no retries; URL and timeout in `application.yml`.
- **Depends on:** 1.
- **Acceptance:** same Tax ID → same score; counter +1 per call, `costUsd = calls × 1.50`; `SLOW` → `Unavailable` in 2.0–2.5 s; `FAIL` → `Unavailable`; `SUCCESS` → `Success`; malformed body → `Unavailable`.
- **Tests:** unit (scorer determinism and range); integration (adapter vs. mock in each mode, with timing assertion).
- **Risks:** read timeout not capping total time (prove with test); hung requests holding threads (bounded hang).
- **Commits:** `[ai] feat(mockbureau): add deterministic mock credit bureau with cost counter` · `[ai] feat(bureau): add HTTP adapter with 2s timeout and failure translation`

### Story 4: Submit use case and API
- **Objective:** validate → claim → one bureau call → decide or Pending → save; all duplicate guarantees.
- **PRD:** §1 server validation; §2 timeout, Pending, no duplicates; §4 save; required tests 2 and 3.
- **Tasks:** `LeaseApplicationService.submit`; `POST /api/applications` (requires UUID `Idempotency-Key`); `GET /by-key/{key}`; request DTO with Bean Validation and masked `toString()`; masked response DTO; `GlobalExceptionHandler`; catch-all handler: generic 500, logs exception class names only. Keep the Tax ID out of Postgres error details (Hibernate logs the failing row on constraint violations); prefer `logServerErrorDetail=false`; the log-capture test must cover a constraint violation.
- **Depends on:** 2, 3.
- **Acceptance:** `SUCCESS` → 201 with decision, score, reason, calls +1 · `FAIL`/`SLOW` → 201 Pending in < 2.5 s · same key twice → same id, second is 200, calls +1 total, one row · same key from 2 concurrent threads → calls +1, one row · invalid Tax ID → 400 with no value echoed in body or logs.
- **Tests (integration):** one per acceptance item, plus log-capture test (invalid Tax ID + bureau failure; full Tax ID absent from output).
- **Risks:** `@Transactional` around the vendor call; self-invocation bypassing proxies; replay while PROCESSING (returns 200 PROCESSING; UI polls). Jackson's ACCEPT_FLOAT_AS_INT is on by default and would silently truncate 1200.50 to 1200. Reject non-integer amounts explicitly and test it.
- **Commits:** `[ai] feat(api): add submit endpoint with idempotency and validation` · `[ai] test: add pending-fallback, duplicate and concurrent submission tests` · `[ai] feat(security): mask Tax ID in DTOs and error handling, add log-capture test`

### Story 5: Read APIs and Pending retry
- **Objective:** list, filter, detail, race-safe Retry.
- **PRD:** §4 list, filter, detail, Retry; §5 masked list.
- **Tasks:** list with optional status filter; detail; retry (`claimForRetry` → 409 if 0 rows; else attempts + 1, call, finalize).
- **Depends on:** 4.
- **Acceptance:** newest first; filter correct; no full Tax ID in any response · Retry PENDING + `SUCCESS` → decided, `decidedAt` set, attempts 2, calls +1 · Retry + `FAIL` → still Pending, reason and `updatedAt` refreshed, calls +1 · Retry APPROVED → 409, calls +0 · two concurrent retries → one 200, one 409, calls +1 · unknown id → 404.
- **Tests (integration):** one per acceptance item; response-body scan for unmasked Tax ID.
- **Risks:** Retry creating a new record; slow stale-window tests (move `updated_at` back instead of sleeping).
- **Commits:** `[ai] feat(api): add list, filter and detail endpoints` · `[ai] feat(api): add race-safe retry for pending applications with tests`

### Story 6: Frontend application form
- **Objective:** usable form with validation, loading, results, refresh recovery.
- **PRD:** §1 field rules, inline errors, loading, result; §2 no duplicates (UI), never hang.
- **Tasks:** form with `validate()` mirroring backend rules; errors on blur and submit; one idempotency key per form in `sessionStorage` (key only); button disabled while in flight; on load with a stored key → `GET /by-key/{key}`; map server 400s to fields; ~5 s fetch abort → poll by key every 500 ms up to ~10 s → "still processing, check Applications"; result card with badge and reason; "New application" clears key and form; plain CSS.
- **Depends on:** 4.
- **Acceptance:** invalid fields show messages and send no request · double click → one POST · refresh during/after submit shows the same result, calls unchanged · `SLOW` → loading, then Pending in ~2 s · no full Tax ID in `sessionStorage`.
- **Tests (Vitest, required):** `validate()` with amounts 499, 500, 50,000, 50,001, `1200.50`, empty; Tax ID valid/invalid; email valid/invalid; required fields.
- **Risks:** key regenerated per render; StrictMode double effects (must not double POST); frontend/backend rule drift.
- **Commit:** `[ai] feat(ui): add application form with validation, loading, results and refresh recovery`

### Story 7: Frontend list, detail, Retry, cost meter
- **Objective:** the screens reviewers click through.
- **PRD:** §4 list, filter, detail, Retry; §2 cost visibility; §5 masking.
- **Tasks:** React Router routes (`/`, `/applications`, `/applications/:id`); list table with status filter; detail with all fields, masked Tax ID, attempts; Retry button gated by `canRetry(status)`, disabled while running, shows 409 message; after a 409 from Retry, reload the application detail to show its current status; cost meter from `/mock-bureau/stats`; Spring fallback to index.html for client routes only; /api and /mock-bureau keep real 404s.
- **Depends on:** 5, 6.
- **Acceptance:** filter and ordering correct; Retry only on Pending and updates in place; cost meter +1 per real call; no screen shows a full Tax ID.
- **Tests (Vitest, required):** `canRetry` for each status; manual checklist for screens.
- **Risks:** stale list after retry; double-click on Retry (backend 409 covers it).
- **Commit:** `[ai] feat(ui): add applications list, detail view, retry and cost meter`

### Story 8: End-to-end verification and hardening
- **Objective:** prove everything against the PRD before writing it up.
- **Tasks:** walk the traceability table; clean clone → `docker compose up --build` → `./test.sh`; grep logs after a failure-heavy session for `\d{2}-\d{7}`; restart persistence check; review AI code for leftover TODOs, unused deps, transactions around the vendor call.
- **Depends on:** 0–7.
- **Acceptance:** every row verified; `./test.sh` passes 3 runs in a row; grep finds nothing; data survives restart.
- **Risks:** late fixes touching earlier stories (keep them small, separate commits).
- **Commits:** `fix(<scope>): <specific issue>` per fix (`[ai]` if mostly AI-written).

### Story 9: Deliverables
- **Objective:** everything reviewers asked for besides code.
- **Tasks:**
  - `README.md`: prerequisites (Docker; JDK 17 for tests; Windows → Git Bash or WSL for `test.sh`), `docker compose up --build`, `./test.sh`, URLs, bureau modes, demo Tax IDs with known scores, short assumptions list.
  - Demo Tax IDs: `12-3456789` (466, always Declined), `11-1111111` (699, Approved up to $25,000, Declined above), `55-5555555` (734, always Approved).
  - `PROCESS.md` (~1 page): plan-first approach; prompts and outcomes per step; ≥ 2 real AI mistakes and how they were caught; hand-written fixes; verification; time spent; next hour.
  - `ai-logs/`: this planning chat plus every Claude Code session, unedited (`/export` at the end of each session).
  - Video (2–5 min): validation error → Approved → Declined → mode `FAIL` → Pending → mode `SUCCESS` → Retry → cost meter +1 → double click / refresh, cost unchanged → status filter → masked Tax ID → restart, data persists → `./test.sh` passing.
- **Depends on:** 8.
- **Acceptance:** a reviewer can run app and tests from the README alone; PROCESS.md covers every PRD bullet; logs complete; video 2–5 min with failure and retry.
- **Commits:** `docs: add README with run and test instructions` · `docs: add PROCESS.md and AI session logs`

## 5. PRD traceability

| Requirement | Stories |
|---|---|
| Form fields, inline validation, loading, results | 1, 4, 6 |
| Mock bureau behaviours and call counter | 3 |
| 2 s timeout, UI never hangs | 3, 4, 6 |
| Failure / timeout → Pending | 1, 3, 4 |
| No duplicate calls (double click, refresh, concurrency) | 2, 4, 6 |
| Decision rules and boundaries | 1 |
| Persistence with status, score, reason, timestamps; survives restart | 0, 2, 8 |
| List (newest first, filter), detail | 2, 5, 7 |
| Retry on Pending (race-safe) | 2, 5, 7 |
| Tax ID masking | 1, 4, 5, 8 |
| Required tests and extras | 1, 4, 5, 6, 7 |
| README, PROCESS.md, logs, setup files, video, `[ai]` commits | 0, 9 |

**Priority:** domain rules first (highest value, lowest risk); bureau and duplicate-call logic next (highest risk and review weight); UI on a proven backend; docs last, with notes taken throughout.
