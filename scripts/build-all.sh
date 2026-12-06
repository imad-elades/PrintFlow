#!/usr/bin/env bash
# Builds the 9 backend jars (tests included). Needs JDK 21. Use --skip-tests to go faster.
set -euo pipefail
cd "$(dirname "$0")/../backend"
FLAGS=""; [ "${1:-}" = "--skip-tests" ] && FLAGS="-DskipTests"
for s in customer-service catalog-service order-service production-service inventory-service iot-quality-service assistant-service notification-service communication-service document-service payment-service gateway digital-twin-service; do
  echo "=== $s"; (cd "$s" && ./mvnw -B -q $FLAGS package)
done
echo "All services built."
