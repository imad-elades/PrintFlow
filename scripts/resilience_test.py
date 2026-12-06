#!/usr/bin/env python3
"""Resilience scenario against a running stack: production-service is killed while an order is confirmed.
Expected: confirm still succeeds (order CONFIRMED, link queued in the outbox), and after production-service
restarts the outbox relay creates the production order exactly once. Needs START_CMD/STOP_CMD (shell commands)."""
import json, os, subprocess, sys, time, urllib.request, urllib.error
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_cleanup
test_cleanup.register_cleanup()
GW = os.getenv("GATEWAY_URL", "http://localhost:8080"); TOK = json.load(open(os.environ["TOKEN_FILE"]))
def api(u, m, p, b=None):
    r = urllib.request.Request(GW + p, method=m, data=json.dumps(b).encode() if b is not None else None,
                               headers={"Authorization": "Bearer " + TOK[u], "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(r, timeout=30) as x: return x.status, json.loads(x.read() or b"null")
    except urllib.error.HTTPError as e: return e.code, e.read().decode()[:200]
sfx = str(int(time.time()))[-7:]
_, cust = api("sales", "POST", "/api/customers", {"customerCode": f"C-R-{sfx}", "type": "BUSINESS", "displayName": "Resilience Co", "email": f"r{sfx}@example.test"})
_, prod = api("sales", "POST", "/api/products", {"reference": f"R-{sfx}", "name": "Tee", "category": "TSHIRT", "basePrice": 10})
_, var = api("sales", "POST", "/api/product-variants", {"productId": prod["id"], "sku": f"R-{sfx}-M", "size": "M", "color": "Noir", "extraPrice": 0})
_, art = api("sales", "POST", "/api/artworks", {"customerId": cust["id"], "name": "L"})
_, ver = api("sales", "POST", "/api/artwork-versions", {"artworkId": art["id"], "versionNumber": 1, "fileUrl": "https://f.example.test/l.png"})
_, q = api("sales", "POST", "/api/quotes", {"customerId": cust["id"], "lines": [{"productVariantId": var["id"], "quantity": 5, "artworkVersionId": ver["id"]}]})
api("sales", "POST", f"/api/quotes/{q['quote']['id']}/send"); _, o = api("sales", "POST", f"/api/quotes/{q['quote']['id']}/accept")
oid = o["order"]["id"]; api("sales", "POST", f"/api/artwork-versions/{ver['id']}/approve", {"comment": "ok"})
subprocess.run(os.environ["STOP_CMD"], shell=True); time.sleep(3)
st, conf = api("sales", "POST", f"/api/orders/{oid}/confirm")
print("confirm while production is DOWN ->", st, conf.get("order", {}).get("status") if isinstance(conf, dict) else conf, "linked:", conf.get("productionLinked") if isinstance(conf, dict) else None)
assert st == 200 and conf["order"]["status"] == "CONFIRMED", "confirm must not fail because a downstream service is down"
subprocess.run(os.environ["START_CMD"], shell=True)
for i in range(60):
    time.sleep(3); _, od = api("sales", "GET", f"/api/orders/{oid}")
    if isinstance(od, dict) and od["order"].get("productionOrderId"):
        print(f"SELF-HEALED after ~{(i+1)*3}s: productionOrderId={od['order']['productionOrderId']}")
        _, pos = api("prodmanager", "GET", f"/api/production-orders?size=200")
        n = sum(1 for p in pos["content"] if p.get("orderId") == oid)
        print("production orders for this order:", n); assert n == 1; print("RESILIENCE OK"); sys.exit(0)
print("FAILED: link never healed"); sys.exit(1)
