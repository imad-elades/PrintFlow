#!/usr/bin/env python3
"""Exports PrintFlow data as flat CSV files for Power BI (Get data > Text/CSV, or a OneDrive/SharePoint folder refreshed on a schedule).
Auth: a dedicated read account with the MANAGER role (service-to-service tokens are not allowed on the business APIs).
Env: KEYCLOAK_URL, GATEWAY_URL, EXPORT_USER, EXPORT_PASSWORD, EXPORT_CLIENT_ID (a client with "Direct access grants", default printflow-cli), OUT_DIR.
Each feed is independent: a service that is down is reported and skipped, never written as an empty table."""
import csv, json, os, sys, urllib.parse, urllib.request
KC = os.getenv("KEYCLOAK_URL", "http://localhost:9080"); GW = os.getenv("GATEWAY_URL", "http://localhost:8087")
USER = os.getenv("EXPORT_USER") or sys.exit("EXPORT_USER is required"); PWD = os.getenv("EXPORT_PASSWORD") or sys.exit("EXPORT_PASSWORD is required")
OUT = os.getenv("OUT_DIR", "./powerbi-feeds"); os.makedirs(OUT, exist_ok=True)
d = urllib.parse.urlencode({"grant_type": "password", "client_id": os.getenv("EXPORT_CLIENT_ID", "printflow-cli"), "username": USER, "password": PWD}).encode()
TOK = json.load(urllib.request.urlopen(urllib.request.Request(f"{KC}/realms/PRINTFLOW/protocol/openid-connect/token", data=d)))["access_token"]

def fetch(path):
    rows, page = [], 0
    while True:
        sep = "&" if "?" in path else "?"
        r = urllib.request.Request(f"{GW}{path}{sep}size=200&page={page}", headers={"Authorization": "Bearer " + TOK})
        j = json.load(urllib.request.urlopen(r, timeout=30))
        if isinstance(j, list): return j
        rows += j.get("content", []); 
        if page + 1 >= j.get("page", {}).get("totalPages", 1): return rows
        page += 1

# feed name -> (endpoint, columns)
FEEDS = {
  "orders": ("/api/orders", ["id", "orderNumber", "customerId", "status", "totalAmount", "requiredDate", "createdAt", "updatedAt"]),
  "payments": ("/api/payments", ["id", "orderId", "orderNumber", "customerId", "method", "status", "amount", "currency", "createdAt"]),
  "production_orders": ("/api/production-orders", ["id", "reference", "orderId", "status", "plannedQuantity", "producedQuantity", "dueDate", "createdAt"]),
  "stocks": ("/api/stocks", ["sku", "name", "available", "minThreshold", "low", "unit"]),
  "machines": ("/api/machines", ["id", "code", "name", "type", "status", "lastSeenAt"]),
  "quality_inspections": ("/api/quality-inspections", ["id", "productionOrderId", "result", "inspectedQuantity", "defectQuantity", "createdAt"]),
  "incidents": ("/api/incidents", ["id", "productionOrderId", "severity", "status", "description", "createdAt"]),
  "machine_events": ("/api/machine-events", ["id", "machineId", "type", "severity", "message", "occurredAt"]),
  "telemetry": ("/api/telemetry", ["id", "machineId", "recordedAt", "status", "temperature", "counter", "speed", "cycleTimeSeconds", "metrics.powerKw", "metrics.vibrationMms", "metrics.inkW", "metrics.pressureBar", "metrics.humidityPct"]),
  "customers": ("/api/customers", ["id", "customerCode", "type", "displayName", "createdAt"]),
}
ok = 0
for name, (path, cols) in FEEDS.items():
    try: rows = fetch(path)
    except Exception as e: print(f"SKIP {name}: {e}"); continue
    with open(f"{OUT}/{name}.csv", "w", newline="", encoding="utf-8-sig") as f:
        w = csv.writer(f); w.writerow(cols)
        def cell(r, c):
            for part in c.split("."):
                r = r.get(part, "") if isinstance(r, dict) else ""
            return r
        for r in rows: w.writerow([cell(r, c) for c in cols])
    print(f"OK   {name}: {len(rows)} rows"); ok += 1
sys.exit(0 if ok else 1)
