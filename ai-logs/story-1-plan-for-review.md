# Story 1 plan: Domain model and decision policy

Goal: pure business rules in `lease/domain`, with no Spring, JPA or I/O. No new dependencies, since JUnit 5 params and AssertJ come with `spring-boot-starter-test`.

## Files (main: `backend/src/main/java/com/clicklease/leasedemoapp/lease/domain/`)
- `InvalidDomainValueException`: extends `IllegalArgumentException`. Its messages are fixed text and never contain the input.
- `TaxId`: a record holding `value`. The constructor checks for non-null and `^\d{2}-\d{7}$`, otherwise it throws "Tax ID must use the format XX-XXXXXXX". It has `masked()`, which returns `**-***` plus the last 4 digits, and `toString()` returns `masked()`. The full value is reachable only through `value()`.
- `LeaseAmount`: a record holding `int usd`. Values from 500 to 50,000 inclusive are valid, others throw. It also has `isOverStandardLimit()`, which is true when `usd > 25_000`. Rejecting decimal input is a web-layer job (Story 4), because the domain only sees an `int`.
- `CreditScore`: a record holding `int value`. Values from 300 to 850 inclusive are valid, others throw.
- `ApplicationStatus`: an enum with `PROCESSING, APPROVED, DECLINED, PENDING`.
- `Decision`: a record holding `(ApplicationStatus status, CreditScore score /* null when PENDING */, String reason)`.
- `BureauFailure`: an enum with `TIMEOUT, ERROR` that picks one of the two Pending reason strings (see the open question).
- `DecisionPolicy`: a final class with static methods and no state:
  - `decide(CreditScore, LeaseAmount)` uses threshold 650 when amount ≤ 25,000 and 700 otherwise. `score >= threshold` → APPROVED, else DECLINED. It uses the exact reason strings from CLAUDE.md.
  - `bureauUnavailable(BureauFailure)` returns PENDING with no score and the matching Pending reason.
  - The thresholds and the 25,000 limit are named constants, so the `>` / `>=` boundary appears in one place only.

## Tests (`backend/src/test/java/.../lease/domain/`, plain JUnit 5, parameterized)
- `DecisionPolicyTest`: (649,10k) Declined · (650,10k) Approved · (650,25,000) Approved · (650,25,001) Declined · (699,25,001) Declined · (700,25,001) Approved · (300,500) Declined · (850,50,000) Approved. Each case asserts the status and the exact reason text. Both Pending variants are checked for a null score and the right reason.
- `TaxIdTest`: accepts `12-3456789`. Rejects `123456789`, `12-345678`, `12-34567890`, `ab-cdefghi`, `12 3456789`, the empty string and null. Masking gives `**-***6789`. `String.valueOf(taxId)` is masked. The exception message never contains the input.
- `LeaseAmountTest`: 499 throws, 500 is OK, 50,000 is OK, 50,001 throws. 25,000 and 25,001 are checked against `isOverStandardLimit`.
- `CreditScoreTest`: 299 throws, 300 is OK, 850 is OK, 851 throws.

## Verify
- Run `./test.sh` and report the backend and frontend results honestly.
- Suggested commit (you make it): `[ai] feat(domain): add value objects and decision policy with boundary tests`

## Out of scope
- The `LeaseApplication` entity and its JPA annotations belong to Story 2. `CreditCheckResult` and the bureau code belong to Story 3.

## Open question for you
- PLAN.md says `bureauUnavailable(reason)` but doesn't give the reason's type. I propose a small `BureauFailure` enum (TIMEOUT/ERROR) in the domain, so the adapter in Story 3 maps to it and the two fixed Pending strings live in the policy. The alternative is to pass a free-text string. Is the enum OK?
