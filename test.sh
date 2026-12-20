#!/usr/bin/env bash
# Runs all tests: backend (Maven) then frontend (Vitest). Stops on the first failure.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"

echo "==> Backend tests"
(cd "$ROOT/backend" && ./mvnw -B test)

echo "==> Frontend tests"
cd "$ROOT/frontend"
if [ ! -d node_modules ]; then
  npm ci --no-audit --no-fund
fi
npm test

echo "==> All tests passed"
