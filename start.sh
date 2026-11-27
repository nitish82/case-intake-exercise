#!/usr/bin/env bash
# Starts the backend (port 8080) and the review UI (port 5173) from the committed outputs and fixtures.
# No API key is needed. Needs JDK 21 and Node 20+ on the PATH. Stop with Ctrl+C.
set -euo pipefail
cd "$(dirname "$0")"

(cd backend && ./mvnw -B -q package -DskipTests)
touch backend/target/build.stamp
(cd frontend && npm install --no-audit --no-fund --silent)

java -jar backend/target/caseintake.jar &
BACKEND_PID=$!
trap 'kill "$BACKEND_PID" 2>/dev/null || true' EXIT INT TERM

echo "Backend on http://localhost:8080, UI on http://localhost:5173"
cd frontend && npm run dev
