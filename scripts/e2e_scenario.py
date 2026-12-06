#!/usr/bin/env python3
"""End-to-end demo scenario (spec 13.2) against a running stack, through the Gateway.

  KEYCLOAK_URL=http://localhost:9080 GATEWAY_URL=http://localhost:8080 DEMO_PASSWORD=... python3 scripts/e2e_scenario.py

Uses the dev-only 'printflow-cli' client (password grant). Re-runnable: every record gets a unique suffix.
Exit code 0 only if every step passes (covers AC03-AC10 and the access-denied step of the demo).
"""
import json, os, sys, time, urllib.error, urllib.parse, urllib.request
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_cleanup
test_cleanup.register_cleanup()

KC = os.getenv("KEYCLOAK_URL", "http://localhost:9080")
GW = os.getenv("GATEWAY_URL", "http://localhost:8080")
PWD = os.getenv("DEMO_PASSWORD")
TOKEN_FILE = os.getenv("TOKEN_FILE")  # optional JSON {user: access_token}, skips the password grant
if not PWD and not TOKEN_FILE:
    sys.exit("DEMO_PASSWORD or TOKEN_FILE is required")
SUFFIX = str(int(time.time()))[-7:]
steps = []


def token(user):
    if TOKEN_FILE:
        return json.load(open(TOKEN_FILE))[user]
    data = urllib.parse.urlencode({"grant_type": "password", "client_id": "printflow-cli", "username": user, "password": PWD}).encode()
    with urllib.request.urlopen(urllib.request.Request(f"{KC}/realms/PRINTFLOW/protocol/openid-connect/token", data=data)) as r:
        return json.load(r)["access_token"]


TOKENS = {}


def api(user, method, path, body=None, expect=(200, 201, 202, 204)):
    h = {"Content-Type": "application/json"}
    if user:
        TOKENS.setdefault(user, token(user))
        h["Authorization"] = "Bearer " + TOKENS[user]
    req = urllib.request.Request(GW + path, method=method, headers=h, data=json.dumps(body).encode() if body is not None else None)
    try:
        with urllib.request.urlopen(req) as r:
            status, raw = r.status, r.read()
    except urllib.error.HTTPError as e:
        status, raw = e.code, e.read()
    if status not in expect:
        raise AssertionError(f"{method} {path} as {user}: HTTP {status} {raw[:300]!r}")
    return status, (json.loads(raw) if raw else None)


def step(name, fn):
    try:
        out = fn()
        steps.append((name, True, ""))
        print(f"  OK   {name}")
        return out
    except Exception as e:  # noqa
        steps.append((name, False, str(e)))
        print(f"  FAIL {name}: {e}")
        raise


def main():
    print(f"PrintFlow E2E ({GW}) suffix={SUFFIX}")
    step("AC03 request without token is rejected (401)", lambda: api(None, "GET", "/api/customers", expect=(401,)))
    step("AC04 operator cannot list customers (403)", lambda: api("operator1", "GET", "/api/customers", expect=(403,)))
    step("AC04 operator cannot create materials (403)", lambda: api("operator1", "POST", "/api/materials", {"sku": "X", "name": "X", "category": "INK", "unit": "L"}, expect=(403,)))

    machine = step("create machine", lambda: api("maintenance", "POST", "/api/machines", {"code": f"M-E2E-{SUFFIX}", "name": "E2E DTF", "type": "DTF"})[1])
    mat = step("create material", lambda: api("warehouse", "POST", "/api/materials", {"sku": f"TSHIRT-E2E-{SUFFIX}", "name": "T-shirt blanc M", "category": "BLANK_GARMENT", "unit": "pcs", "minThreshold": 10})[1])
    step("receive 500 pcs", lambda: api("warehouse", "POST", "/api/stock-movements", {"materialId": mat["id"], "type": "RECEIPT", "quantity": 500, "reason": "e2e delivery"}))

    cust = step("AC05 sales creates a customer", lambda: api("sales", "POST", "/api/customers", {"customerCode": f"C-E2E-{SUFFIX}", "type": "BUSINESS", "displayName": "Atlas Textile E2E", "email": f"atlas{SUFFIX}@example.test"})[1])
    prod = step("AC05 create product", lambda: api("sales", "POST", "/api/products", {"reference": f"TS-E2E-{SUFFIX}", "name": "T-shirt coton 180g", "category": "TSHIRT", "basePrice": 45})[1])
    var = step("create variant", lambda: api("sales", "POST", "/api/product-variants", {"productId": prod["id"], "sku": f"TS-E2E-{SUFFIX}-M-BLK", "size": "M", "color": "Noir", "extraPrice": 0})[1])
    step("read product back (AC05)", lambda: api("sales", "GET", f"/api/products/{prod['id']}"))
    art = step("create artwork", lambda: api("sales", "POST", "/api/artworks", {"customerId": cust["id"], "name": "Logo Atlas"})[1])
    ver = step("upload artwork version", lambda: api("sales", "POST", "/api/artwork-versions", {"artworkId": art["id"], "versionNumber": 1, "fileUrl": "https://files.example.test/logo.png"})[1])

    def quote_to_order():
        q = api("sales", "POST", "/api/quotes", {"customerId": cust["id"], "lines": [{"productVariantId": var["id"], "quantity": 100, "artworkVersionId": ver["id"]}]})[1]
        api("sales", "POST", f"/api/quotes/{q['quote']['id']}/send")
        return api("sales", "POST", f"/api/quotes/{q['quote']['id']}/accept")[1]
    order = step("AC06 quote sent and accepted -> DRAFT order", quote_to_order)
    oid = order["order"]["id"]
    step("RG02 confirm refused while artwork not approved (409)", lambda: api("sales", "POST", f"/api/orders/{oid}/confirm", expect=(409,)))
    step("sales approves artwork", lambda: api("sales", "POST", f"/api/artwork-versions/{ver['id']}/approve", {"comment": "ok"}))
    conf = step("AC06 order confirmed", lambda: api("sales", "POST", f"/api/orders/{oid}/confirm")[1])
    assert conf["order"]["status"] == "CONFIRMED" and conf["productionLinked"], conf
    po_id = api("sales", "GET", f"/api/orders/{oid}")[1]["order"]["productionOrderId"]
    step("AC07 production order created from confirmed order", lambda: api("prodmanager", "GET", f"/api/production-orders/{po_id}"))

    step("production requirements (100 T-shirts)", lambda: api("prodmanager", "PUT", f"/api/production-orders/{po_id}/requirements", {"items": [{"materialId": mat["id"], "quantity": 100}]}))
    step("AC08 release reserves stock", lambda: api("prodmanager", "POST", f"/api/production-orders/{po_id}/release"))
    step("AC08 reservation is traced", lambda: api("warehouse", "GET", f"/api/reservations?productionOrderId={po_id}")[1][0]["status"] == "RESERVED" or (_ for _ in ()).throw(AssertionError("not RESERVED")))
    started = step("start production (order -> IN_PRODUCTION)", lambda: api("prodmanager", "POST", f"/api/production-orders/{po_id}/start")[1])
    assert api("sales", "GET", f"/api/orders/{oid}")[1]["order"]["status"] == "IN_PRODUCTION"

    def run_ops():
        for op in started["operations"]:
            api("prodmanager", "PUT", f"/api/production-operations/{op['id']}/assignment", {"assignedTo": "operator1"})
            api("operator2", "POST", f"/api/production-operations/{op['id']}/start", expect=(403,))     # RG09
            api("operator1", "POST", f"/api/production-operations/{op['id']}/start")
            api("operator1", "POST", f"/api/production-operations/{op['id']}/complete", {"completedQuantity": 100, "goodQuantity": 98, "rejectedQuantity": 2})
    step("operations executed by the assigned operator (RG09, RG06, RG07)", run_ops)
    assert api("sales", "GET", f"/api/orders/{oid}")[1]["order"]["status"] == "QUALITY_CHECK"

    def telemetry():
        api("maintenance", "POST", "/api/telemetry", {"machineId": machine["id"], "status": "RUNNING", "temperature": 55.5, "counter": 10, "speed": 1.1, "cycleTimeSeconds": 32})
        st, latest = api("operator1", "GET", f"/api/machines/{machine['id']}/telemetry/latest")
        assert latest["status"] == "RUNNING" and latest["counter"] == 10
    step("AC09 telemetry persisted and readable", telemetry)

    ins = step("AC10 quality inspection PASSED", lambda: api("quality", "POST", "/api/quality-inspections", {"productionOrderId": po_id, "orderId": oid, "inspectedQuantity": 100, "defectQuantity": 2, "result": "PASSED", "defects": [{"defectType": "Tache encre", "quantity": 2}]})[1])
    assert ins["orderUpdated"], ins
    assert api("sales", "GET", f"/api/orders/{oid}")[1]["order"]["status"] == "READY"
    step("order SHIPPED", lambda: api("sales", "POST", f"/api/orders/{oid}/transition", {"toStatus": "SHIPPED"}))
    final = step("order DELIVERED", lambda: api("sales", "POST", f"/api/orders/{oid}/transition", {"toStatus": "DELIVERED"})[1])
    assert final["order"]["status"] == "DELIVERED" and len(final["history"]) >= 7
    def stock():
        page = api("warehouse", "GET", "/api/stocks?size=500")[1]["content"]
        m = next(x for x in page if x["materialId"] == mat["id"])
        assert float(m["onHand"]) == 400.0 and float(m["reserved"]) == 0.0, m
    step("stock consumed (500 -> 400, nothing reserved)", stock)
    step("KPIs available to management", lambda: api("manager", "GET", "/api/quality/kpis"))
    step("dashboard counters available", lambda: api("manager", "GET", "/api/orders/stats"))
    print("\nALL STEPS PASSED")


if __name__ == "__main__":
    try:
        main()
    except Exception:
        bad = [s for s in steps if not s[1]]
        print(f"\n{len(bad)} step(s) failed, {len([s for s in steps if s[1]])} passed")
        sys.exit(1)
