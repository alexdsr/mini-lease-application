# Story 7 plan: list, detail, Retry, cost meter

## Frontend files
- `frontend/src/status.js` (new): `STATUS_LABELS` (moved out of ApplyPage), `canRetry(status)` → true only for `PENDING`, `STATUSES` list for the filter.
- `frontend/src/status.test.js` (new): `canRetry` for PENDING, APPROVED, DECLINED, PROCESSING, plus unknown/undefined → false.
- `frontend/src/api.js`: add `listApplications(status)`, `getApplication(id)`, `retryApplication(id)`, `getBureauStats()`; same `{ status, data }` shape. Only ids and the status filter go in URLs, never the Tax ID.
- `frontend/src/pages/ApplicationsPage.jsx` (new): table (id, business, amount, status badge, created, masked Tax ID), newest first as the server returns it; status `<select>` (All + 4 statuses) kept in `?status=` so filtering is server-side and bookmarkable; rows link to detail.
- `frontend/src/pages/DetailPage.jsx` (new): all response fields, `taxIdMasked`, score, reason, attempts, timestamps; Retry button only when `canRetry(status)`, disabled while running; 200 → replace the record in place; 409 → show the server message and reload the detail; 404 → "Application not found".
- `frontend/src/CostMeter.jsx` (new): header widget "Bureau calls: N · $X.XX" from `/mock-bureau/stats`; refreshes on route change and after Retry (via a small `refreshStats` callback passed down), no background polling.
- `frontend/src/App.jsx`: nav links (Apply, Applications), cost meter in header, routes `/applications` and `/applications/:id`.
- `frontend/src/pages/ApplyPage.jsx`: import `STATUS_LABELS` from `status.js`; call the stats refresh after a result arrives.
- `frontend/src/styles.css`: table, filter, detail list, nav, meter styles (plain CSS).

## Backend file (SPA fallback)
- `lease/web/SpaForwardController.java` (new, or a tiny `web` package at the base if you prefer): `@GetMapping({"/applications", "/applications/{id}"})` → `forward:/index.html`. Only those client routes; `/api/**` and `/mock-bureau/**` are untouched, so real 404s stay.
- Test: `SpaForwardIntegrationTest` (MockMvc on the existing Testcontainers base): `/applications/5` forwards to index.html; `/api/applications/999999` still 404 JSON; `/api/nope` still 404.

## Tests and checks
- `./test.sh` (backend + Vitest), report results.
- Manual checklist (in my reply, for the video): filter and order, Retry on Pending only, 409 path, meter +1 per real call and +0 on 409, no full Tax ID on any screen.

## Out of scope
- No polling of list/detail, no pagination, no new dependencies.

## Questions
1. Is the backend fallback test OK even though the plan only lists Vitest + manual for this story?
2. Detail page for a `PROCESSING` record: show "Processing…" with a manual Refresh button (my proposal), or auto-poll?
3. Cost meter in the header on every page (proposed), or only on Applications?
