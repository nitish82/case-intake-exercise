#!/usr/bin/env bash
# Rebuilds out/ from fixtures/, documents/ and the catalog. No API key, no network (apart from fetching
# build dependencies the first time).
#
#   ./replay.sh [catalog-file]        default: catalog/field_catalog.json
set -euo pipefail
cd "$(dirname "$0")"

CATALOG="${1:-catalog/field_catalog.json}"

(cd backend && ./mvnw -B -q package -DskipTests)

java -jar backend/target/caseintake.jar pipeline replay \
  --catalog "$CATALOG" \
  --documents documents \
  --fixtures fixtures \
  --out out
