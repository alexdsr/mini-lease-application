# Story 5 plan: Read APIs and Pending retry

## Commit 1: list, filter, detail
- `LeaseApplicationService`: add `list(Optional<ApplicationStatus>)` and `get(id)`. They use the existing repo queries `findAllByOrderByCreatedAtDescIdDesc` and `findByStatusOrderByCreatedAtDescIdDesc`, and `get` throws `ApplicationNotFoundException`
- New `web/ApplicationListItem` record: `id, businessName, amountUsd, status, createdAt, taxIdMasked` (masked only)
- Controller: `GET /api/applications?status=` (optional enum param) and `GET /api/applications/{id}` (returns `ApplicationResponse`)
- `GlobalExceptionHandler.typeMismatch`: the message is "Must be a valid UUID" today, so a bad `status` would get that wrong text. Choose the message by parameter type: UUID → current text; enum → "Must be one of APPROVED, DECLINED, PENDING, PROCESSING". The rejected value is never echoed
- Open question: should `?status=PROCESSING` be allowed? I'd allow it (it's a real status) unless you'd rather return 400

## Commit 2: race-safe retry
- Service `retry(id)` with no `@Transactional`: `claimForRetry(id)` (one short tx: status to PROCESSING, attempts + 1) → if 0 rows: `existsById` → 404 if missing, otherwise throw a new `RetryNotAllowedException` (409). Otherwise load the row → `bureau.check(taxId)` with no tx → `finalizeIfProcessing` → re-read and return
- Pull the existing "decide + finalize" code out of `submit` into one private helper so submit and retry share it (no behaviour change)
- Controller: `POST /api/applications/{id}/retry` → 200 with `ApplicationResponse`
- Handler: `RetryNotAllowedException` → 409 `{errors:[{field:null, message:"Only Pending applications can be retried"}]}`
- Logging: id and status only, never the Tax ID

## Tests (Testcontainers + real mock over HTTP, forced mode, call-counter deltas)
- New `ReadApplicationsIntegrationTest`:
  - newest first
  - filter by each status
  - bad status → 400 with no echo
  - detail 200; unknown id → 404
  - scan every response body for the full Tax ID
- New `RetryApplicationIntegrationTest`:
  - PENDING + SUCCESS → APPROVED, `decidedAt` set, attempts 2, calls +1
  - PENDING + FAIL → still PENDING, reason and `updatedAt` refreshed, calls +1
  - APPROVED → 409, calls +0
  - unknown id → 404, calls +0
  - fresh PROCESSING → 409, calls +0
  - PROCESSING with `updated_at` moved back 31 s (by JDBC, no sleep) → 200, calls +1
  - 2 concurrent retries started by a latch → one 200 and one 409, calls +1, and still one row (no new record)
- Pending rows are set up by submitting in FAIL mode, or by JDBC `UPDATE` where that's simpler
- Extend `SubmitTransactionBoundaryTest` with a retry case: no tx active during the bureau call
- Run `./test.sh` and report the results honestly

## Not in scope
- Frontend, pagination, auto-retry, any new dependencies
