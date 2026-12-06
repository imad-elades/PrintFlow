#!/usr/bin/env python3
"""Business-rule tests (spec RG01..RG12 + state machine + RBAC matrix + input validation) against a running stack, through the Gateway.

  TOKEN_FILE=/tmp/tokens.json GATEWAY_URL=http://localhost:8080 python3 scripts/business_rules_test.py
  (or KEYCLOAK_URL + DEMO_PASSWORD like e2e_scenario.py)

Each check is independent: a failure is printed and counted, the run continues. Exit code 1 if any check fails.
"""
import json, os, sys, time, urllib.error, urllib.parse, urllib.request
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_cleanup
test_cleanup.register_cleanup()

KC = os.getenv("KEYCLOAK_URL", "http://localhost:9080"); GW = os.getenv("GATEWAY_URL", "http://localhost:8080")
PWD = os.getenv("DEMO_PASSWORD"); TOKEN_FILE = os.getenv("TOKEN_FILE")
if not PWD and not TOKEN_FILE: sys.exit("DEMO_PASSWORD or TOKEN_FILE is required")
SUF = str(int(time.time()))[-7:]
TOK = {}; RESULTS = []
NIL = "00000000-0000-0000-0000-000000000001"

def token(u):
    if u in TOK: return TOK[u]
    if TOKEN_FILE: TOK[u] = json.load(open(TOKEN_FILE))[u]
    else:
        d = urllib.parse.urlencode({"grant_type": "password", "client_id": "printflow-cli", "username": u, "password": PWD}).encode()
        TOK[u] = json.load(urllib.request.urlopen(urllib.request.Request(f"{KC}/realms/PRINTFLOW/protocol/openid-connect/token", data=d)))["access_token"]
    return TOK[u]

def call(u, m, p, b=None):
    h = {"Content-Type": "application/json"}
    if u: h["Authorization"] = "Bearer " + token(u)
    r = urllib.request.Request(GW + p, method=m, headers=h, data=json.dumps(b).encode() if b is not None else None)
    try:
        with urllib.request.urlopen(r, timeout=30) as x: s, raw = x.status, x.read()
    except urllib.error.HTTPError as e: s, raw = e.code, e.read()
    try: return s, json.loads(raw) if raw else None
    except Exception: return s, raw.decode(errors="replace")[:200]

def check(rule, name, got, want, extra=""):
    ok = got in want if isinstance(want, (tuple, list, set)) and not isinstance(got, (tuple, list)) else got == want
    RESULTS.append((rule, name, ok, got, want))
    print(f"  {'OK  ' if ok else 'FAIL'} [{rule}] {name}" + ("" if ok else f"  -> got {got!r}, expected {want!r} {extra}"))
    return ok

def expect(rule, name, u, m, p, b, want):
    s, body = call(u, m, p, b); check(rule, name, s, want, str(body)[:160]); return s, body

def first(x, *keys):
    for k in keys:
        if isinstance(x, dict) and k in x: x = x[k]
    return x

def fixtures():
    F = {}
    F["cust"] = call("sales", "POST", "/api/customers", {"customerCode": f"C-BR-{SUF}", "type": "BUSINESS", "displayName": "BR Test", "email": f"br{SUF}@example.test"})[1]
    F["prod"] = call("sales", "POST", "/api/products", {"reference": f"TS-BR-{SUF}", "name": "Tee", "category": "TSHIRT", "basePrice": 45})[1]
    F["var"] = call("sales", "POST", "/api/product-variants", {"productId": F["prod"]["id"], "sku": f"TS-BR-{SUF}-M", "size": "M", "color": "Noir", "extraPrice": 0})[1]
    F["art"] = call("sales", "POST", "/api/artworks", {"customerId": F["cust"]["id"], "name": "BR logo"})[1]
    F["mat"] = call("warehouse", "POST", "/api/materials", {"sku": f"MAT-BR-{SUF}", "name": "Blank", "category": "BLANK_GARMENT", "unit": "pcs", "minThreshold": 10})[1]
    call("warehouse", "POST", "/api/stock-movements", {"materialId": F["mat"]["id"], "type": "RECEIPT", "quantity": 50, "reason": "br fixture"})
    F["machine"] = call("maintenance", "POST", "/api/machines", {"code": f"M-BR-{SUF}", "name": "BR machine", "type": "DTF"})[1]
    return F

def order_via_quote(F, qty=10, approve=True, reject=False):
    v = call("sales", "POST", "/api/artwork-versions", {"artworkId": F["art"]["id"], "versionNumber": int(time.time() * 1000) % 100000, "fileUrl": "https://files.example.test/x.png"})[1]
    q = call("sales", "POST", "/api/quotes", {"customerId": F["cust"]["id"], "lines": [{"productVariantId": F["var"]["id"], "quantity": qty, "artworkVersionId": v["id"]}]})[1]
    call("sales", "POST", f"/api/quotes/{q['quote']['id']}/send")
    o = call("sales", "POST", f"/api/quotes/{q['quote']['id']}/accept")[1]
    if approve: call("sales", "POST", f"/api/artwork-versions/{v['id']}/approve", {"comment": "ok"})
    if reject: call("sales", "POST", f"/api/artwork-versions/{v['id']}/reject", {"comment": "no"})
    return o["order"]["id"], v["id"]

def stock_of(mat):
    s, st = call("warehouse", "GET", "/api/stocks?size=500"); return next(x for x in st["content"] if x["materialId"] == mat)

def main():
    print(f"PrintFlow business-rule tests ({GW}) suffix={SUF}")
    F = fixtures(); cid, vid = F["cust"]["id"], F["var"]["id"]; line = {"productVariantId": vid, "quantity": 5}

    print("RG01 confirmed order needs customer, >=1 line, positive quantity")
    expect("RG01", "order without lines rejected", "sales", "POST", "/api/orders", {"customerId": cid, "items": []}, (400, 422))
    expect("RG01", "order without customer rejected", "sales", "POST", "/api/orders", {"items": [line]}, (400, 422))
    expect("RG01", "quantity 0 rejected", "sales", "POST", "/api/orders", {"customerId": cid, "items": [{"productVariantId": vid, "quantity": 0}]}, (400, 422))
    expect("RG01", "negative quantity rejected", "sales", "POST", "/api/orders", {"customerId": cid, "items": [{"productVariantId": vid, "quantity": -3}]}, (400, 422))
    expect("RG01", "unknown customer rejected", "sales", "POST", "/api/orders", {"customerId": NIL, "items": [line]}, (400, 404, 409, 422))
    expect("RG01", "unknown variant rejected", "sales", "POST", "/api/orders", {"customerId": cid, "items": [{"productVariantId": NIL, "quantity": 1}]}, (400, 404, 409, 422))
    s, o = expect("RG01", "valid draft order created", "sales", "POST", "/api/orders", {"customerId": cid, "items": [line]}, (200, 201))
    od = first(o, "order") or {}
    check("RG01", "new order starts as DRAFT", od.get("status"), "DRAFT")
    check("RG01", "total = 5 x catalogue price 45 = 225", float(od.get("totalAmount", -1)), 225.0)

    print("RG02 no production launch without approved artwork")
    oid, v = order_via_quote(F, approve=False)
    expect("RG02", "pending artwork blocks confirm", "sales", "POST", f"/api/orders/{oid}/confirm", None, 409)
    oid2, v2 = order_via_quote(F, approve=False, reject=True)
    expect("RG02", "rejected artwork blocks confirm", "sales", "POST", f"/api/orders/{oid2}/confirm", None, 409)
    s, x = call("sales", "GET", f"/api/orders/{oid2}"); check("RG02", "blocked order stays DRAFT", x["order"]["status"], "DRAFT")
    oid3, v3 = order_via_quote(F, approve=True, qty=10)
    s, conf = expect("RG02", "approved artwork allows confirm", "sales", "POST", f"/api/orders/{oid3}/confirm", None, 200)
    check("RG02", "order is CONFIRMED", first(conf, "order", "status"), "CONFIRMED")
    expect("RG02", "second confirm: idempotent 200 or refused 409", "sales", "POST", f"/api/orders/{oid3}/confirm", None, (200, 409))

    print("RG03 production order references the order by id only")
    s, x = call("sales", "GET", f"/api/orders/{oid3}"); po_id = x["order"].get("productionOrderId")
    check("RG03", "order carries productionOrderId", bool(po_id), True)
    s, po = call("prodmanager", "GET", f"/api/production-orders/{po_id}")
    check("RG03", "production order holds orderId as plain id", str((po.get("order") or po).get("orderId")), oid3)
    s, lst = call("prodmanager", "GET", "/api/production-orders?size=500")
    check("RG03", "exactly one production order for that order", len([y for y in lst.get("content", []) if y.get("orderId") == oid3]), 1)

    print("RG04 stock reservations traceable, available never negative")
    mat = F["mat"]["id"]
    call("prodmanager", "PUT", f"/api/production-orders/{po_id}/requirements", {"items": [{"materialId": mat, "quantity": 9999}]})
    s, rel = call("prodmanager", "POST", f"/api/production-orders/{po_id}/release"); check("RG04", "release with insufficient stock refused", s, (409, 400), str(rel)[:150])
    call("prodmanager", "PUT", f"/api/production-orders/{po_id}/requirements", {"items": [{"materialId": mat, "quantity": 20}]})
    expect("RG04", "release with enough stock succeeds", "prodmanager", "POST", f"/api/production-orders/{po_id}/release", None, 200)
    s, rs = call("warehouse", "GET", f"/api/reservations?productionOrderId={po_id}")
    check("RG04", "reservation traced (RESERVED, 20)", (rs[0]["status"], float(rs[0]["reservedQuantity"])) if rs else None, ("RESERVED", 20.0))
    m = stock_of(mat); check("RG04", "available = onHand - reserved = 30", float(m["available"]), 30.0)
    expect("RG04", "second release idempotent or refused", "prodmanager", "POST", f"/api/production-orders/{po_id}/release", None, (200, 409))
    check("RG04", "reserved still 20 after repeated release", float(stock_of(mat)["reserved"]), 20.0)
    expect("RG04", "issue larger than available refused", "warehouse", "POST", "/api/stock-movements", {"materialId": mat, "type": "ISSUE", "quantity": 500, "reason": "too much"}, (400, 409, 422))
    check("RG04", "onHand unchanged by refused issue", float(stock_of(mat)["onHand"]), 50.0)

    print("RG05 movements are history; corrections are adjustments")
    s, mv = expect("RG05", "receipt recorded", "warehouse", "POST", "/api/stock-movements", {"materialId": mat, "type": "RECEIPT", "quantity": 5, "reason": "rg05"}, (200, 201))
    mid = (mv or {}).get("id")
    expect("RG05", "movement cannot be edited (PUT)", "warehouse", "PUT", f"/api/stock-movements/{mid}", {"quantity": 1}, (404, 405))
    expect("RG05", "movement cannot be deleted", "warehouse", "DELETE", f"/api/stock-movements/{mid}", None, (404, 405))
    expect("RG05", "quantity 0 refused", "warehouse", "POST", "/api/stock-movements", {"materialId": mat, "type": "RECEIPT", "quantity": 0, "reason": "x"}, (400, 422))
    b = float(stock_of(mat)["onHand"])
    expect("RG05", "adjustment accepted", "warehouse", "POST", "/api/stock-movements", {"materialId": mat, "type": "ADJUSTMENT", "quantity": -2, "reason": "count"}, (200, 201))
    check("RG05", "adjustment -2 changes onHand by -2", float(stock_of(mat)["onHand"]) - b, -2.0)
    s, hist = call("warehouse", "GET", f"/api/stock-movements?materialId={mat}&size=100")
    check("RG05", "history keeps every movement with author", (len(hist["content"]) >= 3, all(x.get("createdBy") for x in hist["content"])), (True, True))

    print("RG06/RG07/RG09 operations")
    s, started = expect("RG06", "start production", "prodmanager", "POST", f"/api/production-orders/{po_id}/start", None, 200)
    ops = (started or {}).get("operations", []); check("RG06", "operations generated", len(ops) >= 1, True)
    op = ops[0]["id"]
    expect("RG09", "assignment by production manager", "prodmanager", "PUT", f"/api/production-operations/{op}/assignment", {"assignedTo": "operator1"}, 200)
    expect("RG09", "other operator cannot start", "operator2", "POST", f"/api/production-operations/{op}/start", None, 403)
    expect("RG09", "sales cannot start", "sales", "POST", f"/api/production-operations/{op}/start", None, 403)
    expect("RG09", "assigned operator starts", "operator1", "POST", f"/api/production-operations/{op}/start", None, 200)
    C = f"/api/production-operations/{op}/complete"
    expect("RG06", "complete without quantity refused", "operator1", "POST", C, {}, (400, 422))
    expect("RG06", "complete with quantity 0 refused", "operator1", "POST", C, {"completedQuantity": 0, "goodQuantity": 0, "rejectedQuantity": 0}, (400, 409, 422))
    expect("RG07", "good+rejected < completed refused", "operator1", "POST", C, {"completedQuantity": 10, "goodQuantity": 5, "rejectedQuantity": 2}, (400, 409, 422))
    expect("RG07", "good+rejected > completed refused", "operator1", "POST", C, {"completedQuantity": 10, "goodQuantity": 9, "rejectedQuantity": 3}, (400, 409, 422))
    expect("RG07", "negative rejected refused", "operator1", "POST", C, {"completedQuantity": 10, "goodQuantity": 12, "rejectedQuantity": -2}, (400, 409, 422))
    s, x = call("sales", "GET", f"/api/orders/{oid3}"); check("RG08", "order not READY while operation open", x["order"]["status"], "IN_PRODUCTION")
    expect("RG06", "valid completion 10 = 9 + 1", "operator1", "POST", C, {"completedQuantity": 10, "goodQuantity": 9, "rejectedQuantity": 1}, 200)
    expect("RG06", "completing twice refused", "operator1", "POST", C, {"completedQuantity": 10, "goodQuantity": 9, "rejectedQuantity": 1}, (400, 409))
    s, po = call("prodmanager", "GET", f"/api/production-orders/{po_id}")
    for o2 in (po.get("operations") or []):
        if o2["id"] == op: continue
        call("prodmanager", "PUT", f"/api/production-operations/{o2['id']}/assignment", {"assignedTo": "operator1"})
        call("operator1", "POST", f"/api/production-operations/{o2['id']}/start")
        call("operator1", "POST", f"/api/production-operations/{o2['id']}/complete", {"completedQuantity": 10, "goodQuantity": 10, "rejectedQuantity": 0})

    print("RG08 READY only after closure and validated quality")
    s, x = call("sales", "GET", f"/api/orders/{oid3}"); check("RG08", "operations done -> QUALITY_CHECK, not READY", x["order"]["status"], "QUALITY_CHECK")
    expect("RG08", "manual transition to READY refused", "sales", "POST", f"/api/orders/{oid3}/transition", {"toStatus": "READY"}, (400, 403, 409))
    expect("RG08", "FAILED inspection recorded", "quality", "POST", "/api/quality-inspections", {"productionOrderId": po_id, "orderId": oid3, "inspectedQuantity": 10, "defectQuantity": 6, "result": "FAILED", "defects": [{"defectType": "Bavure", "quantity": 6}]}, (200, 201))
    s, x = call("sales", "GET", f"/api/orders/{oid3}"); check("RG08", "FAILED inspection does not make order READY", x["order"]["status"] != "READY", True, x["order"]["status"])
    expect("RG08", "defects > inspected refused", "quality", "POST", "/api/quality-inspections", {"productionOrderId": po_id, "orderId": oid3, "inspectedQuantity": 10, "defectQuantity": 11, "result": "PASSED"}, (400, 409, 422))
    expect("RG08", "operator cannot record inspection", "operator1", "POST", "/api/quality-inspections", {"productionOrderId": po_id, "orderId": oid3, "inspectedQuantity": 10, "defectQuantity": 0, "result": "PASSED"}, 403)
    call("quality", "POST", "/api/quality-inspections", {"productionOrderId": po_id, "orderId": oid3, "inspectedQuantity": 10, "defectQuantity": 0, "result": "PASSED"})
    s, x = call("sales", "GET", f"/api/orders/{oid3}"); check("RG08", "PASSED inspection -> READY", x["order"]["status"], "READY")

    print("State machine")
    T = f"/api/orders/{oid3}/transition"
    expect("FSM", "READY -> DRAFT refused", "sales", "POST", T, {"toStatus": "DRAFT"}, (400, 409))
    expect("FSM", "READY -> DELIVERED (skip SHIPPED) refused", "sales", "POST", T, {"toStatus": "DELIVERED"}, (400, 409))
    expect("FSM", "READY -> SHIPPED", "sales", "POST", T, {"toStatus": "SHIPPED"}, 200)
    expect("FSM", "SHIPPED -> DELIVERED", "sales", "POST", T, {"toStatus": "DELIVERED"}, 200)
    expect("FSM", "DELIVERED -> CANCELLED refused", "sales", "POST", T, {"toStatus": "CANCELLED"}, (400, 409))
    expect("FSM", "unknown status refused", "sales", "POST", T, {"toStatus": "BANANA"}, (400, 422))
    oc, _v = order_via_quote(F, approve=True)
    expect("FSM", "DRAFT order can be cancelled", "sales", "POST", f"/api/orders/{oc}/transition", {"toStatus": "CANCELLED"}, 200)
    expect("FSM", "CANCELLED order cannot be confirmed", "sales", "POST", f"/api/orders/{oc}/confirm", None, (400, 409))
    expect("FSM", "unknown order -> 404", "sales", "GET", f"/api/orders/{NIL}", None, 404)
    expect("FSM", "malformed id -> 400/404", "sales", "GET", "/api/orders/not-a-uuid", None, (400, 404))

    print("RG10 telemetry")
    mid = F["machine"]["id"]
    expect("RG10", "unknown machine refused", "maintenance", "POST", "/api/telemetry", {"machineId": NIL, "status": "RUNNING"}, (400, 404, 422))
    expect("RG10", "missing machine refused", "maintenance", "POST", "/api/telemetry", {"status": "RUNNING"}, (400, 422))
    expect("RG10", "invalid status refused", "maintenance", "POST", "/api/telemetry", {"machineId": mid, "status": "FLYING"}, (400, 422))
    expect("RG10", "valid telemetry accepted", "maintenance", "POST", "/api/telemetry", {"machineId": mid, "status": "RUNNING", "temperature": 60, "counter": 7, "recordedAt": "2026-01-02T03:04:05.000Z"}, (200, 201, 202))
    s, lat = call("operator1", "GET", f"/api/machines/{mid}/telemetry/latest")
    check("RG10", "latest telemetry keeps sent timestamp", str((lat or {}).get("recordedAt", ""))[:19], "2026-01-02T03:04:05")
    expect("RG10", "operator cannot post telemetry", "operator1", "POST", "/api/telemetry", {"machineId": mid, "status": "RUNNING"}, 403)

    print("RG11 history with author and date")
    s, x = call("sales", "GET", f"/api/orders/{oid3}"); h = x["history"]
    check("RG11", "order history has >= 7 steps", len(h) >= 7, True, len(h))
    check("RG11", "each row has author and date", all(y.get("changedBy") and y.get("changedAt") for y in h), True)
    check("RG11", "chronological", [y["changedAt"] for y in h] == sorted(y["changedAt"] for y in h), True)

    print("RG12 role matrix")
    M = [(None, "GET", "/api/customers", 401), ("operator1", "GET", "/api/customers", 403), ("warehouse", "GET", "/api/customers", 403),
         ("sales", "GET", "/api/customers", 200), ("manager", "GET", "/api/customers", 200), ("admin", "GET", "/api/customers", 200),
         ("operator1", "POST", "/api/materials", (400, 403)), ("sales", "POST", "/api/stock-movements", (400, 403)), ("quality", "POST", "/api/stock-movements", (400, 403)),
         ("sales", "POST", "/api/machines", (400, 403)), ("operator1", "POST", "/api/quality-inspections", (400, 403)),
         ("operator1", "GET", "/api/production-orders", 200), ("warehouse", "GET", "/api/stocks", 200),
         ("operator1", "GET", "/api/quality/kpis", 200), ("maintenance", "GET", "/api/machines", 200), (None, "GET", "/api/machines", 401),
         ("operator1", "POST", "/api/orders", (400, 403)), (None, "POST", "/api/orders", 401)]
    for u, m, p, want in M:
        s, _ = call(u, m, p, {} if m == "POST" else None); check("RG12", f"{u or 'anonymous'} {m} {p}", s, want)
    r = urllib.request.Request(GW + "/api/orders", headers={"Authorization": "Bearer " + token("sales")[:-6] + "AAAAAA"})
    try: urllib.request.urlopen(r); fs = 200
    except urllib.error.HTTPError as e: fs = e.code
    check("RG12", "token with altered signature rejected", fs, 401)

    print("Input robustness")
    s, b = call("warehouse", "GET", "/api/reservations"); check("VAL", "missing required parameter gives 400 (not 403)", s, 400)
    s, b = call("sales", "GET", "/api/no-such-resource"); check("VAL", "unknown API path gives 404 or 403 from gateway, never 5xx", s < 500, True)
    s, b = call("sales", "POST", "/api/customers", {"customerCode": f"C-BR-{SUF}", "type": "BUSINESS", "displayName": "Dup"}); check("VAL", "duplicate customer code refused", s, (409, 400))
    s, b = call("sales", "POST", "/api/customers", {"type": "BUSINESS"}); check("VAL", "customer without name/code refused", s, (400, 422))
    s, b = call("sales", "POST", "/api/customers", {"customerCode": "x" * 500, "type": "BUSINESS", "displayName": "Long"}); check("VAL", "oversized field refused cleanly", s, (400, 422))
    s, b = call("sales", "POST", "/api/customers", {"customerCode": "<script>", "type": "NOPE", "displayName": "X"}); check("VAL", "invalid enum refused", s, (400, 422))
    for name, path in [("negative page size", "/api/customers?size=-5"), ("huge page size", "/api/customers?size=100000"), ("SQL-injection-like search", "/api/customers?q=%27%3B%20DROP%20TABLE%20customers%3B--"), ("garbage path id", "/api/orders/not-json")]:
        s, b = call("sales", "GET", path); check("VAL", f"{name}: no 5xx", s < 500, True, s)
    check("VAL", "errors are JSON with correlationId", isinstance(b, dict) and "correlationId" in b, True, str(b)[:100])

    bad = [r for r in RESULTS if not r[2]]
    print(f"\n{len(RESULTS) - len(bad)} passed, {len(bad)} failed, {len(RESULTS)} checks")
    json.dump([{"rule": r[0], "check": r[1], "ok": r[2], "got": str(r[3]), "want": str(r[4])} for r in RESULTS], open(os.getenv("OUT", "/tmp/business_rules_results.json"), "w"), indent=1)
    sys.exit(1 if bad else 0)

if __name__ == "__main__":
    main()
