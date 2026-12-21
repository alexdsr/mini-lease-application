# Mini Lease Application

A business owner applies for an equipment lease. The app calls a mocked credit bureau, decides (Approved / Declined / Pending), and saves the result. Pending applications can be retried. Every bureau call costs $1.50, so the app never calls the bureau twice for the same submission.

Stack: Java 17, Spring Boot 3.5.16, PostgreSQL 18, Flyway, React + Vite, Docker Compose. Plan, architecture and decisions: [docs/PLAN.md](docs/PLAN.md). How it was built with AI: [PROCESS.md](PROCESS.md) and [ai-logs/](ai-logs/README.md).

Demo video: [https://drive.google.com/file/d/1MAHrdRbadNHOuUyVeQxakJ0W3X9N_tzi/view?usp=drive_link](#)

## Prerequisites

- Docker, running. It is needed for the app and for the tests (Testcontainers starts `postgres:18`).
- JDK 17 and Node 26.15.1, to run `./test.sh`.
- On Windows: run `./test.sh` from Git Bash or WSL.

## Run the app

```bash
docker compose up --build
```

Then open:

| URL | What |
|---|---|
| http://localhost:8080/ | Application form |
| http://localhost:8080/applications | List, newest first, filter by status |
| http://localhost:8080/applications/{id} | Detail, with Retry on Pending |

Data is stored in the `lease-db-data` volume and survives `docker compose down` / `up`. To change host ports, copy `.env.example` to `.env` and edit `APP_PORT` / `DB_PORT`.

## Run the tests

```bash
./test.sh
```

Runs the backend tests (`./mvnw test`, with Testcontainers and the real mock bureau over HTTP) and then the frontend tests (Vitest). It stops on the first failure.

## API

| Method & path | Purpose |
|---|---|
| `POST /api/applications` + header `Idempotency-Key: <uuid>` | Submit (201 new, 200 replay, 400 validation) |
| `GET /api/applications/by-key/{key}` | Recover a submission after a page refresh |
| `GET /api/applications?status=` | List, newest first, optional status filter |
| `GET /api/applications/{id}` | Detail |
| `POST /api/applications/{id}/retry` | Retry a Pending application (409 if not Pending or already in progress) |

## Mock credit bureau

The mock vendor runs inside the same app and is called over real HTTP.

- `POST /mock-bureau/credit-score` with `{ "taxId": "12-3456789" }` returns `{ "score": n }`. The score is deterministic per Tax ID (SHA-256 mapped to 300–850).
- `GET /mock-bureau/stats` returns `{ "calls", "costUsd" }`. The counter is in memory and resets on restart; the per-application `bureauAttempts` field persists.
- `PUT /mock-bureau/mode` with `{ "mode": "..." }` changes behaviour. **Demo-only**: it is always enabled and has no auth.

| Mode | Behaviour |
|---|---|
| `RANDOM` (default) | 200 ms–3 s delay; about 20% failures, split between HTTP 500 and a hang (bounded at 5 s) |
| `FAIL` | Always HTTP 500 |
| `SLOW` | Responds after 3 s, past the app's 2 s limit, so the app times out |
| `SUCCESS` | Always answers with the score after 200 ms |

Example:

```bash
curl -X PUT localhost:8080/mock-bureau/mode -H 'Content-Type: application/json' -d '{"mode":"FAIL"}'
```

### Demo Tax IDs

| Tax ID | Score | Outcome |
|---|---|---|
| `12-3456789` | 466 | Always Declined |
| `11-1111111` | 699 | Approved up to $25,000, Declined above |
| `55-5555555` | 734 | Always Approved |

## Documented behaviour

- **About half of submits in `RANDOM` mode end Pending.** The PRD asks for a mock delay of up to 3 s and about 20% failures, while the app gives up after 2 s. Both come from the PRD, so many calls time out by design. Use `SUCCESS` mode for a clean demo, or Retry.
- **The mock counts invalid requests as paid calls.** A request with a malformed Tax ID still increments the counter, like a real vendor that charges per call.
- **Flyway warns about PostgreSQL 18** at startup: it is newer than Flyway's tested versions. Migrations were verified on PostgreSQL 18.7.

## Assumptions

- Amount is whole dollars, 500 to 50,000 inclusive; decimals are rejected, never rounded.
- "Same submission" means the same idempotency key (one UUID per form, kept across refresh). A new form with a known Tax ID is a new, paid submission. Reusing a key with a different body returns the original application.
- A submission stuck in Processing for more than 30 s (for example after a crash) can be claimed by Retry.
- No automatic bureau retries; Retry is manual and only on Pending.
- The full Tax ID is stored in plain text in the database (needed for Retry; fake data). It is masked everywhere else: logs, errors, API responses, the UI. Encryption is a production follow-up.
- No auth, no pagination; the database credentials in `docker-compose.yml` are fake and local-only.
- Email validation uses Bean Validation's `@Email`, which accepts addresses like `a@b`.

## Troubleshooting

- If Maven downloads fail during `docker compose up --build`, check for a VPN or DNS issue.
