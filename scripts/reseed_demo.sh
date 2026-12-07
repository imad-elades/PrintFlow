#!/usr/bin/env bash
# Re-seeds demo data idempotently and verifies that the dashboard KPIs are populated.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

export GATEWAY_URL="${GATEWAY_URL:-http://localhost:8080}"
export KEYCLOAK_URL="${KEYCLOAK_URL:-http://localhost:9080}"
PY="$(command -v python3 || command -v python)"

"$PY" scripts/seed_demo.py
if [ "${ENABLE_DEMO_SEED:-false}" = "true" ] || [ "${1:-}" = "--exhaustive" ]; then
  "$PY" scripts/seed_demo_exhaustive.py
fi

"$PY" - <<'PYCHECK'
import json, os, sys, urllib.parse, urllib.request
sys.path.insert(0, os.path.join(os.getcwd(), "scripts"))
import test_cleanup
test_cleanup.load_dotenv()

kc, gw, pwd = os.environ["KEYCLOAK_URL"], os.environ["GATEWAY_URL"], os.environ["DEMO_PASSWORD"]
d = urllib.parse.urlencode({"grant_type": "password", "client_id": "printflow-cli", "username": "manager", "password": pwd}).encode()
tok = json.loads(urllib.request.urlopen(urllib.request.Request(f"{kc}/realms/PRINTFLOW/protocol/openid-connect/token", data=d)).read())["access_token"]
def get(p):
    return json.loads(urllib.request.urlopen(urllib.request.Request(gw + p, headers={"Authorization": "Bearer " + tok})).read())
orders = get("/api/orders/stats")
prods = get("/api/production-orders/stats")
kpis = get("/api/quality/kpis")
stocks = get("/api/stocks?size=50").get("content", [])
alerts = get("/api/stock-alerts")
tot_orders = sum(v for v in orders.values() if isinstance(v, (int, float)))
by_status = prods.get("byStatus") if isinstance(prods.get("byStatus"), dict) else prods
tot_ofs = sum(v for v in by_status.values() if isinstance(v, (int, float)))
inspected = kpis.get("inspectedTotal", kpis.get("totalInspected", 0))
print(f"DASHBOARD_CHECK orders={tot_orders} ofs={tot_ofs} stocks={len(stocks)} alerts={len(alerts)} inspected={inspected}")
assert tot_orders > 0, f"no orders: {orders}"
assert tot_ofs > 0, f"no production orders: {prods}"
assert len(stocks) > 0, "no stocks"
assert len(alerts) > 0, f"no low-stock alerts: {alerts}"
assert inspected > 0, f"no quality inspections: {kpis}"
print("RESEED DEMO OK")
PYCHECK
