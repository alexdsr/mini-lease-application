# Story 2: Persistence plan

## Commit 1: `[ai] feat(persistence): add Flyway schema and LeaseApplication aggregate`
- `db/migration/V1__create_lease_application.sql`: the schema and two indexes from PLAN.md §3, copied exactly.
- `lease/domain/LeaseApplication.java`: JPA entity (jakarta annotations only, no Spring) mapped to that table.
  - Columns are plain fields (`String taxId`, `int amountUsd`, `Short creditScore`, `Instant` timestamps, `@Enumerated(STRING) status`); getters return value objects (`taxId()` → `TaxId`, `amount()` → `LeaseAmount`, `creditScore()` → `Optional<CreditScore>`).
  - Factory `LeaseApplication.newSubmission(key, businessName, owner, email, TaxId, LeaseAmount)`: status PROCESSING, attempts 1.
  - Behaviour: `applyDecision(Decision, Instant now)` (sets status/score/reason; `decidedAt` only for APPROVED/DECLINED); `isRetryable()`.
  - Masked `toString()` (id, status, `taxIdMasked` only). Protected no-arg constructor for JPA; no public setters.
  - DB defaults own `created_at`/`updated_at` (`insertable=false, updatable=false`) because the native queries below set them with `now()`.
- Unit test `LeaseApplicationTest`: factory state, `applyDecision` for each outcome, `toString()` has no full Tax ID.

## Commit 2: `[ai] feat(persistence): add atomic insert and claim queries with tests`
- `lease/persistence/LeaseApplicationRepository` (`JpaRepository<LeaseApplication, Long>`), native queries:
  - `Optional<Long> insertIfAbsent(...)`: `INSERT ... ON CONFLICT (idempotency_key) DO NOTHING RETURNING id` (status PROCESSING, attempts 1).
  - `int claimForRetry(id)`: conditional UPDATE from CLAUDE.md, and in the same statement `bureau_attempts = bureau_attempts + 1, updated_at = now()`.
  - `int finalizeIfProcessing(id, status, score, reason, decidedAt)`: `... WHERE id = ? AND status = 'PROCESSING'`, sets `updated_at = now()`.
  - `findByIdempotencyKey(UUID)`, `findAllByOrderByCreatedAtDesc()`, `findByStatusOrderByCreatedAtDesc(status)`.
  - Modifying queries use `@Modifying(clearAutomatically = true)` so later reads see fresh rows.
- Test base `PostgresContainerTest`: one shared static `postgres:18` container with `@ServiceConnection`.
- `LeaseDemoApplicationTests`: remove the three exclusions, extend the base (Flyway + `ddl-auto=validate` now run on real Postgres).
- `LeaseApplicationRepositoryTest` (`@DataJpaTest`, `replace = NONE`, extends base), one test per acceptance item:
  - Same key twice: first returns an id, second returns empty; one row.
  - `claimForRetry`: PENDING → 1 (attempts +1); APPROVED → 0; fresh PROCESSING → 0; PROCESSING with `updated_at` moved back 31 s via JdbcTemplate → 1.
  - `finalizeIfProcessing`: PROCESSING → 1; already decided → 0.
  - List newest first (explicit `created_at` values set); status filter returns only matching rows.
  - CHECK constraints: amount 499 and score 900 fail with `DataIntegrityViolationException`.
- No `application.yml` changes needed: `ddl-auto: validate` and SQL logging off are already set.

## Open questions
1. The entity sits in `lease/domain` with JPA annotations, as CLAUDE.md's layout says. Is that fine, given Story 1 kept the domain "no Spring" (JPA isn't Spring)?
2. Should `claimForRetry` increment `bureau_attempts` in the same UPDATE? I recommend yes: one atomic statement, no second transaction step.
3. Tests need Docker running locally. `./test.sh` fails without it, and the README will say so in Story 9.

## Verify
- `./test.sh`, reporting the result honestly.
