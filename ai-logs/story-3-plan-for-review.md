# Story 3 plan: Credit bureau (mock vendor + HTTP adapter)

Two commits, as in PLAN.md: mock vendor first, then the adapter. No new dependencies.

## Part A: mock vendor (`mockbureau/`)
- `CreditScoreScorer`: SHA-256 of the Tax ID digits (dashes stripped), first 8 bytes as unsigned long, `300 + (n % 551)`.
- `BureauMode` enum: `RANDOM | FAIL | SLOW | SUCCESS`; held in a `MockBureauModeHolder` (`AtomicReference`, default `RANDOM`).
- `MockBureauBehavior` interface (`delayMillis()`, `outcome()`) with a `RandomMockBureauBehavior` bean using `ThreadLocalRandom`: delay 200–3000 ms; ~10% HTTP 500, ~10% hang, rest success. Tests replace the bean, so no real randomness.
- `Sleeper` interface (default `Thread::sleep`) so unit tests don't really wait.
- Forced modes: `SUCCESS` = 200 with score after a short fixed delay (200 ms); `FAIL` = immediate 500; `SLOW` = hang 5 s then 500 (bounded, never forever).
- `CallCounter`: `AtomicLong`, incremented on every POST (including failures, since each call costs); `costUsd = calls × 1.50` as `BigDecimal`.
- `MockBureauController`: `POST /mock-bureau/credit-score` `{taxId}` → `{score}`; `GET /mock-bureau/stats` → `{calls, costUsd}`; `PUT /mock-bureau/mode` `{mode}` → 204.
- Request record overrides `toString()` to mask; logs only the masked Tax ID.

## Part B: adapter (`lease/bureau/`)
- `CreditBureauClient` port: `CreditCheckResult check(TaxId taxId)`.
- `CreditCheckResult` sealed interface: `Success(CreditScore score)` | `Unavailable(BureauFailure reason)` (reuses the existing domain enum: TIMEOUT vs ERROR).
- `HttpCreditBureauClient` on `RestClient` + `JdkClientHttpRequestFactory`, connect timeout 500 ms.
- Overall 2 s deadline: run the call on a small bounded executor and `future.get(2s)`; on timeout cancel and return `Unavailable(TIMEOUT)`. A read timeout alone does not cap total time (slow body drip), hence the explicit deadline.
- Catch everything (timeout, connect error, 4xx/5xx, bad JSON, missing/out-of-range score) → `Unavailable(ERROR)`; never throws, no retries.
- Log only failure category and masked Tax ID.
- Config in `application.yml`: `bureau.base-url` (default `http://localhost:${server.port}`), `bureau.timeout: 2s`, `bureau.connect-timeout: 500ms`, bound via a `@ConfigurationProperties` record.

## Tests
- Unit `CreditScoreScorerTest`: same Tax ID → same score; range 300–850 over many IDs.
- Unit `MockBureauControllerTest`-style test of mode/outcome logic with fake behavior + no-op sleeper; counter +1 per call, cost = calls × 1.50, thread-safe under latch-started threads.
- Integration `HttpCreditBureauClientIT` (`@SpringBootTest(RANDOM_PORT)`, extends `PostgresContainerTest`, real HTTP to the mock):
  SUCCESS → `Success` with the scorer's score; FAIL → `Unavailable(ERROR)`; SLOW → `Unavailable(TIMEOUT)` with elapsed 2.0–2.5 s; malformed body / out-of-range score → `Unavailable(ERROR)` via a tiny test-only controller.
- Run `./test.sh` and report.

## Questions for you
1. OK that `SUCCESS` uses a fixed 200 ms delay (not random up to 3 s) so tests stay deterministic?
2. Count failed/hung mock calls in the cost meter? I assume yes (vendor charges per call).
3. OK to reuse the domain `BureauFailure` enum as the `Unavailable` reason instead of a free-text string?
