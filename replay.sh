#!/usr/bin/env bash
# Rebuilds out/ from fixtures/, documents/ and the catalog. No API key, no network (apart from fetching
# build dependencies the first time).
#
#   ./replay.sh [catalog-file]        default: catalog/field_catalog.json
set -euo pipefail
cd "$(dirname "$0")"

CATALOG="${1:-catalog/field_catalog.json}"

JAR=backend/target/caseintake.jar
STAMP=backend/target/build.stamp
# Rebuild only when the code changed since the last build. The jar itself carries a fixed date (a reproducible build),
# so a stamp file written after each successful build is compared instead. Skipping the build is also what lets replay
# run while the app is up: on Windows a running server keeps the jar open and it cannot be rebuilt.
if [ ! -f "$JAR" ] || [ ! -f "$STAMP" ] || [ -n "$(find backend/src backend/pom.xml -newer "$STAMP" -print -quit)" ]; then
  (cd backend && ./mvnw -B -q package -DskipTests)
  touch "$STAMP"
fi

java -jar "$JAR" pipeline replay \
  --catalog "$CATALOG" \
  --documents documents \
  --fixtures fixtures \
  --out out
