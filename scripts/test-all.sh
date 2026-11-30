#!/usr/bin/env bash
# Runs every automated test: 8 Maven modules, simulator, Angular unit tests (if node_modules installed).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
for s in customer-service catalog-service order-service production-service inventory-service iot-quality-service assistant-service gateway; do
  echo "=== $s"; (cd "$ROOT/backend/$s" && ./mvnw -B -q test)
done
echo "=== iot-simulator"; (cd "$ROOT/iot-simulator" && python3 -m unittest -q test_simulator)
if [ -d "$ROOT/frontend/web/node_modules" ]; then echo "=== web"; (cd "$ROOT/frontend/web" && npm run check --silent); fi
echo "All tests passed."
