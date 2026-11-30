#!/usr/bin/env bash
# Copies backend/_shared/java/* into every service (package placeholder __PKG__ replaced). Run after editing _shared.
set -euo pipefail
cd "$(dirname "$0")/../backend"
declare -A PKG=([customer-service]=customer [catalog-service]=catalog [order-service]=order [production-service]=production [inventory-service]=inventory [iot-quality-service]=iotquality)
for svc in "${!PKG[@]}"; do
  p=${PKG[$svc]}; base="$svc/src/main/java/com/printflow/$p"
  mkdir -p "$base/platform" "$base/security"
  for f in BearerRelayClient ServiceTokenProvider; do sed "s/__PKG__/$p/g" _shared/java/$f.java > "$base/security/$f.java"; done
  sed "s/__PKG__/$p/g" _shared/java/CorrelationIdFilter.java > "$base/platform/CorrelationIdFilter.java"
  if [ "$svc" = order-service ] || [ "$svc" = production-service ]; then
    mkdir -p "$base/platform/outbox"
    for f in OutboxEvent OutboxRepository OutboxHandler OutboxService; do sed "s/__PKG__/$p/g" _shared/java/$f.java > "$base/platform/outbox/$f.java"; done
  fi
done
echo "shared sources synced"
