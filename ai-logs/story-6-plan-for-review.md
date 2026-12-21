# Story 6 plan: Frontend application form

## Files
- New `frontend/src/validation.js`: pure `validate(values)` returns `{ field: message }`, mirroring `SubmitApplicationRequest` (same max lengths and the same messages, so server errors read the same).
- New `frontend/src/validation.test.js`: replaces the placeholder `App.test.js`, which I delete.
- New `frontend/src/api.js`: `submitApplication(body, key, signal)` and `getByKey(key)`. Both return `{ status, data }` and never throw on a 4xx.
- New `frontend/src/pages/ApplyPage.jsx`: the form, the loading state, the result card, refresh recovery.
- New `frontend/src/styles.css`, imported in `main.jsx`. Plain CSS only.
- Edit `App.jsx`: route `/` → `ApplyPage`. Story 7 adds the other routes and the nav.

## Validation rules
- All six fields required (blank or whitespace counts as empty).
- Tax ID `^\d{2}-\d{7}$`. Email `^[^\s@]+@[^\s@]+$`, as loose as `@Email` (D19), so the two sides agree.
- Amount is a text input. Digits only, otherwise "Enter a whole dollar amount" (so `1200.50` fails). Range is 500–50,000, otherwise "Amount must be between $500 and $50,000". Never rounded.
- Errors show on blur and on submit. Submit with any error sends no request.

## Idempotency and refresh
- The key is made with `crypto.randomUUID()` on the first valid submit and saved to `sessionStorage` before the POST. Only the key is saved. It is never made during render, so StrictMode can't change it.
- A `submittingRef` guard plus a disabled button: a double click sends one POST.
- On mount with a stored key: `GET /by-key/{key}`. 200 shows the result (or polls if PROCESSING). 404 shows an empty form and keeps the key.
- A 5 s `AbortController` on the POST. On abort, or when the response is PROCESSING, poll by key every 500 ms for up to 10 s. After that, show "Still processing, check Applications".
- On a server 400, map `errors[]` to the fields. On a network error or 5xx, show a generic message and keep the key, so a resubmit is a free replay.
- "New application" clears the key, the form and the result.

## Result card
- Status badge (Approved / Declined / Pending / Processing…), reason, score if present, masked Tax ID, amount.

## Tests (Vitest)
- Amount: 499, 500, 50,000, 50,001, `1200.50`, empty, `abc`. Tax ID: valid, plus bad formats. Email valid/invalid. Each field required. Then run `./test.sh`.
- No component tests (testing-library isn't approved). Manual check against the acceptance list in `npm run dev`, including the `SLOW` mode.

## Questions
- Should the amount accept commas (`25,000`)? I propose no: digits only, to keep one rule on both sides.
- OK to delete the placeholder `App.test.js`?
