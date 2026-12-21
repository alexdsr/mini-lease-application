# Story 9 plan: Deliverables (README, PROCESS.md, AI logs, video)

## Files I will write
- `README.md` (new, repo root)
- `PROCESS.md` (new, repo root)
- No code, no dependency, compose or test changes. You commit.

## README.md
- One-paragraph overview, then prerequisites: Docker; JDK 17 for tests (Docker for Testcontainers); Node only for local frontend dev; Windows → Git Bash or WSL for `./test.sh`.
- Run: `docker compose up --build`, then the URLs (app `http://localhost:8080`, list, detail); optional `.env` port overrides from `.env.example`.
- Test: `./test.sh` (backend then frontend, stops on first failure).
- API table summary and mock bureau section: `PUT /mock-bureau/mode` with RANDOM/FAIL/SLOW/SUCCESS, `GET /mock-bureau/stats`, demo-only note, counter resets on restart (D17).
- Demo Tax IDs: 12-3456789 (466), 11-1111111 (699), 55-5555555 (734), with expected outcomes.
- Short assumptions list taken from the decisions log (D3, D4, D7, D8, D12, D14, D15, D19), plus a link to docs/PLAN.md.

## PROCESS.md (~1 page)
- Plan-first approach: planning chat → PLAN.md → CLAUDE.md rules → one story per session with approval gates.
- Prompts and outcomes per story (one line each, Story 0–9).
- At least 2 real AI mistakes and how they were caught, taken from ai-logs and commits (e.g. the Story 4 error-detail fix in ce0f08d). I will quote what the logs show, not invent anything.
- Hand-written fixes, verification (tests, log grep, restart check from Story 8), time spent, what I'd do with one more hour.

## Verification
- Confirm the three demo scores against the running mock (`curl` to `/mock-bureau/credit-score`) or the scorer, since no test pins them yet.
- Follow the README from scratch myself: `docker compose up --build`, then `./test.sh`; report results.
- Grep both docs for anything that looks like a full Tax ID outside the documented demo IDs.

## Left for you (manual)
- `/export` this session into `ai-logs/11-claude-code-story-9.txt`; logs stay unedited.
- Record the 2–5 min video following the Story 9 script.
- Fill in actual time spent and the "hand-written fixes" list if my draft misses any.

## Open questions
- Is there a video link to put in the README, or leave a placeholder?
- Time spent: the commits span Dec 20 12:44 → Dec 21 02:43. Should I use that or your own number?
