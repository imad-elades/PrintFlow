#!/usr/bin/env bash
# Build the Angular app and copy it into the gateway's static dir, then rebuild the gateway jar so it serves the SPA.
set -euo pipefail
cd "$(dirname "$0")/.."
cd frontend/web && npx ng build --configuration production
cd ../..
rm -rf backend/gateway/src/main/resources/static/*
cp -r frontend/web/dist/browser/* backend/gateway/src/main/resources/static/ 2>/dev/null || cp -r frontend/web/dist/* backend/gateway/src/main/resources/static/
cd backend/gateway && ./mvnw -B -q -DskipTests package
echo "frontend deployed into gateway static/"
