# PROCESS.md

## The plan, and planning first

I planned before writing any code. In a separate Claude chat I reviewed the PRD, then worked through four steps, approving each one before moving on: a requirements analysis (ambiguities, risks, acceptance criteria, assumptions), an architecture design (schema, API, duplicate-call strategy, timeout handling, masking, testing, trade-offs), a plan of 10 testable stories, and the AI setup files. The result is committed as `docs/PLAN.md` (decisions log D1–D19) and `CLAUDE.md` (rules Claude Code loads every session).

Key assumptions I made: amounts are whole dollars, 500 and 50,000 inclusive; "same submission" means the same idempotency key; no score caching (Retry really calls again); the Tax ID is masked everywhere, not only on the list page; Retry works only on Pending.

## Workflow

Each story ran in a fresh Claude Code session: *"Read docs/PLAN.md and plan Story N. Wait for my approval."* I reviewed the plan (often checking it with the planning chat), sent corrections, let it implement, then read the diff, ran `./test.sh` and checked by hand before committing myself (`[ai]` tag on AI-written commits). I exported each session to `ai-logs/`.

What I changed or rejected, by story:
- **S0:** required checking every frontend version with `npm view`; widened `.gitattributes` to LF for all files.
- **S1:** removed a duplicated 25,000 boundary; added `Decision` invariants; flagged Jackson's float-to-int coercion (1200.50 → 1200) for Story 4.
- **S2:** rejected a second, unguarded write path (see below); all writes go through guarded SQL (D18).
- **S3:** made SLOW a *late success* to prove late answers are ignored; required counter checks after spotting a random-port bug that would have let failure tests pass for the wrong reason.
- **S4:** approved dropping a transaction helper class, but required a test proving no transaction is open during the bureau call; added log-capture cases.
- **S5–S7:** clearer 409 message and a detail reload after it; form locks once a request may have reached the server; deep-link check run on the Docker build.

## Where the AI was wrong, and how I noticed

1. **Postgres 18 and Flyway.** The planning AI said moving to Postgres 18 removed a Flyway compatibility risk. The Story 0 startup log showed Flyway warning that it only supports up to 17. I kept 18 after Story 2 proved the migrations work on 18.7, and documented the warning.
2. **A second, unguarded write path.** Claude Code's Story 2 plan let the entity create and update itself (`newSubmission` + `save`, `applyDecision`) alongside the guarded queries. That would have bypassed the duplicate-call protection. I caught it in plan review.
3. **Node version.** The planning AI couldn't confirm Node 26.15.1 and suggested 26.13.0. I asked it to double-check; the release feed showed 26.15.1 was the newest LTS.
4. **Two wrong diagnoses.** In Story 0, Claude Code called a Docker build failure "transient"; the rebuild failed again and the real cause was my VPN breaking DNS. In Story 8, it reported the container was running old code; on investigation, it had compared the wrong image ID.

Smaller: it overwrote my staged `.gitattributes` without reading it, and `PLAN.md` omitted the catch-all error handler that the design included.

## What I wrote or fixed by hand

The decisions above, plus: stack and versions (Spring Boot 3.5.16 chosen knowingly over 4.x, Node 26.15.1, Postgres 18); `.gitignore` and `.gitattributes`; pointing `CLAUDE.md` at the local PRD; disconnecting the VPN; every commit and push. Most of the code is AI-written; my part was the decisions, review and corrections.

## How I checked that it works

- `./test.sh`: 148 backend tests (Testcontainers Postgres 18, real HTTP to the mock) and 45 Vitest tests, passing 3 runs in a row. They cover the 649/650 and 25,000/25,001 boundaries, FAIL/SLOW → Pending under 2.5 s, one bureau call for sequential and concurrent duplicates, one 200 + one 409 for concurrent retries, and no Tax ID in logs. The log test was confirmed by briefly disabling the protection and seeing it fail.
- By hand: the form in the browser (validation, double click, refresh, session storage), the Docker build at :8080 (deep links, Retry, masking), and `curl` (201, then 200 on replay, cost meter at 1).
- Story 8: a live session cost exactly the expected 21 calls; no full Tax ID in the Docker logs; data survived `down`/`up`; a clean clone from GitHub built and passed.

**Known limitations:** about half of RANDOM submits end Pending (a 3 s maximum delay against a 2 s limit, plus 20% failures, both from the PRD); the mock counts invalid requests as paid; malformed requests to the mock bypass my error handler; each timeout logs two warnings; frontend tests cover pure functions only.

## Time, and the next hour

Time spent: I spent several hours because I wanted to do a spec-driven development approach and break down the development into various stories. I wanted to demonstrate how to use an agile approach with AI.

With another hour: browser tests (e.g. Playwright) for double click and refresh; a from-scratch `--no-cache` build in a clean environment; encrypting the Tax ID at rest; upgrading to Spring Boot 4.x with a Flyway that supports Postgres 18.
