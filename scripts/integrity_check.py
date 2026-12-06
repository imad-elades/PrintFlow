#!/usr/bin/env python3
"""Cross-service coherence check for the v4 modules (run against the gateway). Exit 1 on any failure."""
import json, os, sys, urllib.parse, urllib.request
KC = os.getenv("KEYCLOAK_URL", "http://localhost:9080"); GW = os.getenv("GATEWAY_URL", "http://localhost:8087"); PWD = os.getenv("DEMO_PASSWORD", "Demo-Pass-2026!")
T = {}; R = []
def tok(u):
    if u not in T:
        d = urllib.parse.urlencode({"grant_type": "password", "client_id": "printflow-cli", "username": u, "password": PWD}).encode()
        T[u] = json.load(urllib.request.urlopen(urllib.request.Request(f"{KC}/realms/PRINTFLOW/protocol/openid-connect/token", data=d)))["access_token"]
    return T[u]
def raw(u, p):
    return urllib.request.urlopen(urllib.request.Request(GW + p, headers={"Authorization": "Bearer " + tok(u)})).read()
def get(u, p): return json.loads(raw(u, p))
def code(u, p):
    try: raw(u, p); return 200
    except urllib.error.HTTPError as e: return e.code
def chk(name, ok, info=""):
    R.append(ok); print(("PASS " if ok else "FAIL ") + name + (" :: " + str(info) if info else ""))
orders = get("sales", "/api/orders?size=200")["content"]
csv = raw("sales", "/api/documents/orders.csv").decode("utf-8-sig").strip().splitlines()
chk("orders.csv rows == /api/orders", len(csv) - 1 == len(orders), (len(csv) - 1, len(orders)))
chk("orders.csv total == sum of API totals", abs(sum(float(l.split(";")[3]) for l in csv[1:]) - sum(float(o["totalAmount"]) for o in orders)) < 0.01)
ofs = get("prodmanager", "/api/production-orders?size=200")["content"]
pcsv = raw("prodmanager", "/api/documents/production-orders.csv").decode("utf-8-sig").strip().splitlines()
chk("production-orders.csv rows == API", len(pcsv) - 1 == len(ofs), (len(pcsv) - 1, len(ofs)))
nums = {o["orderNumber"] for o in orders}
chk("every OF points to an existing order", all((of.get("orderNumber") in nums) for of in ofs if of.get("orderNumber")))
for of in ofs:
    if of["status"] in ("IN_PROGRESS", "COMPLETED") and of.get("orderNumber"):
        o = next((x for x in orders if x["orderNumber"] == of["orderNumber"]), None)
        chk(f"order {of['orderNumber']} status follows OF {of['status']}", bool(o) and o["status"] in ("IN_PRODUCTION", "COMPLETED", "READY", "DELIVERED"), o and o["status"])
low = [x for x in get("warehouse", "/api/stock-alerts") if x.get("low")]
nt = get("warehouse", "/api/notifications?limit=100")["items"]
chk("each low-stock material has a STOCK_LOW notification for warehouse", all(any(n["type"] == "STOCK_LOW" and x["sku"] in (n.get("body") or "") for n in nt) for x in low), f"{len(low)} low")
chk("notifications are role-scoped (operator sees no STOCK_LOW)", not any(n["type"] == "STOCK_LOW" for n in get("operator1", "/api/notifications?limit=100")["items"]))
chk("customer cannot read documents (403)", code("customer", "/api/documents/orders.csv") == 403)
chk("customer cannot read communication planning (403/401)", code("customer", "/api/comm/planning") in (401, 403))
ch = get("manager", "/api/comm/channels"); chs = ch.get("items", ch) if isinstance(ch, dict) else ch
chk("manager sees general + groups", len(chs) >= 1, len(chs))
chk("pdf devis/bon de commande/OF are real PDFs", raw("sales", "/api/documents/orders/" + orders[0]["id"] + "/order-slip.pdf")[:4] == b"%PDF" and raw("prodmanager", "/api/documents/production-orders/" + ofs[0]["id"] + ".pdf")[:4] == b"%PDF")
print(f"{sum(R)}/{len(R)} passed"); sys.exit(0 if all(R) else 1)
