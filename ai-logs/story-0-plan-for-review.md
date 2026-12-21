# Story 0: project skeleton, Docker, test script

**Goal:** `docker compose up --build` serves a React placeholder on `:8080`, and `./test.sh` passes. No domain code, schema, or endpoints.

## Backend (`backend/`)
- `pom.xml`: Boot 3.5.16 parent, Java 17, only the approved dependencies. Maven wrapper (`mvnw`, `mvnw.cmd`, `.mvn/`).
- `LeaseDemoApplication.java` in `com.clicklease.leasedemoapp`.
- `application.yml`: datasource from env vars, `ddl-auto=validate`, `open-in-view=false`, SQL logging off.
- `LeaseDemoApplicationTests`: context loads. There is no test DB until Story 2, so this test alone excludes the DataSource, JPA and Flyway auto-configuration.

## Frontend (`frontend/`, plain JavaScript)
- `package.json` + lockfile, exact versions: react and react-dom 19.3.1, react-router 8.5.5, vite 8.4.4, plugin-react 6.3.1, vitest 5.1.2.
- `index.html`, `main.jsx`, `App.jsx` (one placeholder route), `App.test.js` (one trivial test).
- `vite.config.js`: proxies `/api` and `/mock-bureau` to `:8080`.
- `.npmrc` pinned to `registry.npmjs.org`. **Your global npm config points to a private JFrog registry and its login fails (E401).** Without the pin, installs fail here and the lockfile could hold URLs reviewers can't reach. Your global config stays untouched.

## Docker and root files
- `Dockerfile`: `node:26.15.1` → Maven/JDK 17 → JRE 17. Dependency layers are cached, and the React build is copied into Spring's static resources. Tests run through `test.sh`, not the image build.
- `docker-compose.yml`: `postgres:18` with healthcheck, and `app` waiting for `service_healthy`. The named volume mounts at `/var/lib/postgresql`, because version 18 moved its data directory.
- `.env.example` for ports. `.env` is gitignored, so compose has defaults and a clean clone runs without it.
- `test.sh`: `./mvnw test`, then `npm ci` if `node_modules` is missing, then `npm test`. Stops on the first failure.
- `.gitattributes`: LF for `mvnw` and `*.sh` (your git has `autocrlf=true`). `.dockerignore`; add `target/`, `node_modules/`, `dist/` to `.gitignore`.

## Verification
- Run `./test.sh`, then `docker compose up --build` and check `:8080` returns the placeholder.
- Write a marker table to the DB, run `down` then `up`, confirm it survived, then drop it.
- **Please start Docker Desktop first:** its engine isn't running now.

## Please confirm
1. JavaScript rather than TypeScript: the approved list has no `typescript`.
2. `.npmrc`, `.gitattributes`, `.dockerignore` and `.env.example` are additions to the plan's file list.
3. Refreshing a deep link such as `/applications/1` needs a Spring fallback to `index.html`. No story covers it; I suggest Story 7.

**Commits (yours):** `[ai] chore: scaffold Spring Boot and React apps`, then `[ai] chore(docker): add multi-stage Dockerfile, compose and test script`. The docs commit already exists.
