#!/usr/bin/env python3
"""Payment + e-mail tests through the Gateway (test mode simulator). Needs payment-service, order-service, customer-service, an SMTP sink on SMTP_HOST:SMTP_PORT.
  TOKEN_FILE=/tmp/tokens.json GATEWAY_URL=http://localhost:8087 MAIL_DIR=/tmp/mails python3 scripts/payment_test.py
MAIL_DIR is optional (my sandbox sink writes .eml files there); with Mailpit use its web inbox instead."""
import hashlib, hmac, json, os, sys, time, urllib.error, urllib.request
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_cleanup
test_cleanup.register_cleanup()
GW = os.getenv("GATEWAY_URL", "http://localhost:8080"); TF = os.getenv("TOKEN_FILE") or sys.exit("TOKEN_FILE required")
SECRET = os.getenv("PAYMENT_WEBHOOK_SECRET", "dev-only-webhook-secret-change-me"); MAIL_DIR = os.getenv("MAIL_DIR")
T = json.load(open(TF)); R = []
def call(u, m, p, b=None, raw=None, hdr=None):
    h = {"Content-Type": "application/json", **(hdr or {})}
    if u: h["Authorization"] = "Bearer " + (T[u] if isinstance(T[u], str) else T[u]["access_token"])
    d = raw if raw is not None else (json.dumps(b).encode() if b is not None else None)
    try:
        with urllib.request.urlopen(urllib.request.Request(GW + p, method=m, headers=h, data=d), timeout=30) as x: s, body = x.status, x.read()
    except urllib.error.HTTPError as e: s, body = e.code, e.read()
    try: return s, json.loads(body) if body else None
    except Exception: return s, None
def check(name, got, want):
    ok = got == want if isinstance(got, tuple) or not isinstance(want, (tuple, list, set)) else got in want
    R.append(ok); print(f"  {'OK  ' if ok else 'FAIL'} {name}" + ("" if ok else f" -> got {got!r}, expected {want!r}"))
def mails(): return len(os.listdir(MAIL_DIR)) if MAIL_DIR and os.path.isdir(MAIL_DIR) else None
CARD = lambda n: {"cardNumber": n, "expMonth": 12, "expYear": 2030, "cvc": "123", "email": "client@example.test"}
cat = call("customer", "GET", "/api/product-variants?size=1")[1]["content"][0]
s, o = call("customer", "POST", "/api/orders/mine", {"items": [{"productVariantId": cat["id"], "quantity": 3}]}); check("customer creates own order", s, (200, 201))
oid = (o.get("order") or o)["id"]; total = (o.get("order") or o)["totalAmount"]
print("config"); s, c = call("customer", "GET", "/api/payments/config"); check("config says test mode", (s, c["mode"]), (200, "test"))
print("intent")
s, p = call("customer", "POST", "/api/payments/intents", {"orderId": oid}); check("intent created", s, 201); pid = p["id"]
check("amount comes from the order (not from the client)", float(p["amount"]), float(total)); check("status REQUIRES_PAYMENT", p["status"], "REQUIRES_PAYMENT")
s, p2 = call("customer", "POST", "/api/payments/intents", {"orderId": oid}); check("second intent reuses the open one", p2["id"], pid)
check("unknown order refused", call("customer", "POST", "/api/payments/intents", {"orderId": "00000000-0000-0000-0000-000000000001"})[0], (404, 502))
check("operator cannot create an intent", call("operator1", "POST", "/api/payments/intents", {"orderId": oid})[0], 403)
print("pay")
check("real-looking card refused in test mode", call("customer", "POST", f"/api/payments/{pid}/pay", CARD("4111111111111111"))[0], 400)
check("bad card number refused", call("customer", "POST", f"/api/payments/{pid}/pay", CARD("12"))[0], 400)
s, r = call("customer", "POST", f"/api/payments/{pid}/pay", CARD("4000 0000 0000 0002")); check("declined card -> FAILED", (s, r["status"]), (200, "FAILED")); check("reason given", bool(r["failureReason"]), True)
check("retry after failure", call("customer", "POST", f"/api/payments/{pid}/retry")[1]["status"], "REQUIRES_PAYMENT")
m0 = mails(); s, r = call("customer", "POST", f"/api/payments/{pid}/pay", CARD("4242 4242 4242 4242")); check("good card -> SUCCEEDED", (s, r["status"], r["cardLast4"]), (200, "SUCCEEDED", "4242"))
if m0 is not None: time.sleep(1.5); check("receipt e-mail delivered to SMTP", mails(), m0 + 1)
check("paying twice refused", call("customer", "POST", f"/api/payments/{pid}/pay", CARD("4242424242424242"))[0], 409)
check("new intent on a paid order refused", call("customer", "POST", "/api/payments/intents", {"orderId": oid})[0], 409)
print("webhook")
body = json.dumps({"paymentId": pid, "event": "payment.failed", "reason": "replay"}).encode()
check("webhook without signature refused", call(None, "POST", "/api/payments/webhook", raw=body)[0], 401)
check("webhook with wrong signature refused", call(None, "POST", "/api/payments/webhook", raw=body, hdr={"X-PF-Signature": "00" * 32})[0], 401)
sig = hmac.new(SECRET.encode(), body, hashlib.sha256).hexdigest()
s, r = call(None, "POST", "/api/payments/webhook", raw=body, hdr={"X-PF-Signature": sig}); check("signed replay accepted but a paid payment stays SUCCEEDED", (s, r["status"]), (200, "SUCCEEDED"))
print("visibility and refund")
check("customer sees own payments", any(x["id"] == pid for x in call("customer", "GET", "/api/payments/mine")[1]), True)
check("customer cannot list all payments", call("customer", "GET", "/api/payments")[0], 403)
check("operator cannot list payments", call("operator1", "GET", "/api/payments")[0], 403)
check("sales can list payments", call("sales", "GET", "/api/payments")[0], 200)
check("customer cannot refund", call("customer", "POST", f"/api/payments/{pid}/refund")[0], 403)
s, r = call("sales", "POST", f"/api/payments/{pid}/refund"); check("sales refunds -> REFUNDED", (s, r["status"]), (200, "REFUNDED"))
check("refund twice refused", call("sales", "POST", f"/api/payments/{pid}/refund")[0], 409)
print("smtp test"); s, r = call("admin", "POST", "/api/payments/test-email", {"to": "ops@example.test"}); check("admin SMTP test sends", (s, r.get("sent")), (200, True))
check("sales cannot use SMTP test", call("sales", "POST", "/api/payments/test-email", {"to": "x@example.test"})[0], 403)
print("methods: COD and bank transfer")
s, c = call("customer", "GET", "/api/payments/config"); codes = [m["code"] for m in c["methods"]]
check("config lists enabled methods", all(m in codes for m in ("TEST_CARD", "COD", "BANK_TRANSFER")), True)
s, o2 = call("customer", "POST", "/api/orders/mine", {"items": [{"productVariantId": cat["id"], "quantity": 1}]}); oid2 = (o2.get("order") or o2)["id"]
check("unknown method refused", call("customer", "POST", "/api/payments/intents", {"orderId": oid2, "method": "WESTERN_UNION"})[0], 400)
check("CMI accepted once store keys are configured", call("customer", "POST", "/api/payments/intents", {"orderId": oid2, "method": "CMI"})[0], 201)
s, pc = call("customer", "POST", "/api/payments/intents", {"orderId": oid2, "method": "COD"}); check("COD intent created", (s, pc["status"], pc["method"]), (201, "REQUIRES_PAYMENT", "COD"))
check("card pay refused on a COD payment", call("customer", "POST", f"/api/payments/{pc['id']}/pay", CARD("4242 4242 4242 4242"))[0], 409)
check("customer cannot mark collected", call("customer", "POST", f"/api/payments/{pc['id']}/collect")[0], 403)
m0 = mails(); s, r = call("sales", "POST", f"/api/payments/{pc['id']}/collect"); check("sales marks COD collected -> SUCCEEDED", (s, r["status"]), (200, "SUCCEEDED"))
if m0 is not None: time.sleep(1.5); check("COD receipt e-mail delivered", mails(), m0 + 1)
s, o3 = call("customer", "POST", "/api/orders/mine", {"items": [{"productVariantId": cat["id"], "quantity": 2}]}); oid3 = (o3.get("order") or o3)["id"]
s, pt = call("customer", "POST", "/api/payments/intents", {"orderId": oid3, "method": "BANK_TRANSFER"}); check("transfer intent created", (s, pt["method"]), (201, "BANK_TRANSFER"))
check("customer cannot validate own transfer", call("customer", "POST", f"/api/payments/{pt['id']}/validate-transfer")[0], 403)
s, r = call("sales", "POST", f"/api/payments/{pt['id']}/reject-transfer", {"reason": "Virement non reçu (test)"}); check("sales rejects transfer -> FAILED with reason", (s, r["status"], r["failureReason"]), (200, "FAILED", "Virement non reçu (test)"))
check("customer retries a rejected transfer", call("customer", "POST", f"/api/payments/{pt['id']}/retry")[1]["status"], "REQUIRES_PAYMENT")
s, r = call("sales", "POST", f"/api/payments/{pt['id']}/validate-transfer"); check("sales validates transfer -> SUCCEEDED", (s, r["status"]), (200, "SUCCEEDED"))
check("collect refused on a card payment", call("sales", "POST", f"/api/payments/{pid}/collect")[0], 409)
print("youcan pay adapter (sandbox keys)")
YCP_KEY = os.getenv("YOUCANPAY_PRIVATE_KEY", "pri_sandbox_test123")  # must match the service env; test value, not a real credential
s, c = call("customer", "GET", "/api/payments/config"); codes = [m["code"] for m in c["methods"]]
check("provider keys auto-activate YOUCANPAY", "YOUCANPAY" in codes, True)
s, o4 = call("customer", "POST", "/api/orders/mine", {"items": [{"productVariantId": cat["id"], "quantity": 1}]}); oid4 = (o4.get("order") or o4)["id"]
s, py = call("customer", "POST", "/api/payments/intents", {"orderId": oid4, "method": "YOUCANPAY"}); check("youcanpay intent created", (s, py["method"]), (201, "YOUCANPAY"))
s, sess = call("customer", "GET", f"/api/payments/{py['id']}/youcanpay-session")
check("session with fake sandbox keys -> clean 502 (real outbound call answered, needs real keys)", s, 502)
body = json.dumps({"event_name": "transaction.paid", "payload": {"transaction": {"id": "tx_test_1", "order_id": py["id"], "status": 1}}}).encode()
check("ycp webhook without signature refused", call(None, "POST", "/api/payments/webhook/youcanpay", raw=body)[0], 401)
check("ycp webhook with wrong signature refused", call(None, "POST", "/api/payments/webhook/youcanpay", raw=body, hdr={"X-YOUCANPAY-SIGNATURE": "00" * 32})[0], 401)
sig = hmac.new(YCP_KEY.encode(), body, hashlib.sha256).hexdigest()
check("ycp webhook valid sig but unknown order -> 404", call(None, "POST", "/api/payments/webhook/youcanpay", raw=json.dumps({"event_name": "transaction.paid", "payload": {"transaction": {"id": "tx_x", "order_id": "00000000-0000-0000-0000-000000000000", "status": 1}}}).encode(), hdr={"X-YOUCANPAY-SIGNATURE": hmac.new(YCP_KEY.encode(), json.dumps({"event_name": "transaction.paid", "payload": {"transaction": {"id": "tx_x", "order_id": "00000000-0000-0000-0000-000000000000", "status": 1}}}).encode(), hashlib.sha256).hexdigest()})[0], 404)
m0 = mails(); s, r = call(None, "POST", "/api/payments/webhook/youcanpay", raw=body, hdr={"X-YOUCANPAY-SIGNATURE": sig}); check("signed transaction.paid -> SUCCEEDED (anonymous, like the real provider)", (s, r["status"]), (200, "SUCCEEDED"))
if m0 is not None: time.sleep(1.5); check("youcanpay receipt e-mail delivered", mails(), m0 + 1)
failbody = json.dumps({"event_name": "transaction.failed", "payload": {"transaction": {"id": "tx_test_1", "order_id": py["id"], "status": 0}}}).encode()
failbody_sig = hmac.new(YCP_KEY.encode(), failbody, hashlib.sha256).hexdigest()
s, r = call(None, "POST", "/api/payments/webhook/youcanpay", raw=failbody, hdr={"X-YOUCANPAY-SIGNATURE": failbody_sig}); check("replayed transaction.failed after paid stays SUCCEEDED", (s, r["status"]), (200, "SUCCEEDED"))
print("paypal adapter (sandbox app credentials)")
s, c = call("customer", "GET", "/api/payments/config"); codes = [m["code"] for m in c["methods"]]
check("provider keys auto-activate PAYPAL", "PAYPAL" in codes, True)
s, o5 = call("customer", "POST", "/api/orders/mine", {"items": [{"productVariantId": cat["id"], "quantity": 1}]}); oid5 = (o5.get("order") or o5)["id"]
s, pp = call("customer", "POST", "/api/payments/intents", {"orderId": oid5, "method": "PAYPAL"}); check("paypal intent created", (s, pp["method"]), (201, "PAYPAL"))
s, r = call("customer", "GET", f"/api/payments/{pp['id']}/youcanpay-session"); check("youcanpay session refused on a paypal payment", s, 409)
s, r = call("customer", "POST", f"/api/payments/{pp['id']}/paypal-order")
check("paypal-order with fake app credentials -> clean 502 (real OAuth call answered, needs real sandbox app)", s, 502)
s, r = call("customer", "POST", f"/api/payments/{pp['id']}/paypal-capture"); check("paypal-capture without a created order refused", s, 409)
check("operator cannot create a paypal order", call("operator1", "POST", f"/api/payments/{pp['id']}/paypal-order")[0], 403)
print("cmi adapter (hosted page, test store keys)")
import base64, urllib.parse
CMI_KEY = os.getenv("CMI_STORE_KEY", "cmi_fake_storekey_12345")  # must match the service env; test value, not a real credential
def cmi_hash(params):
    items = sorted(((k, (v or '').strip()) for k, v in params.items() if k.lower() not in ('hash', 'encoding')), key=lambda kv: kv[0].lower())
    data = '|'.join(v.replace('\\', '\\\\').replace('|', '\\|') for k, v in items)
    return base64.b64encode(hmac.new(CMI_KEY.encode(), data.encode(), hashlib.sha512).digest()).decode()
s, c = call("customer", "GET", "/api/payments/config"); codes = [m["code"] for m in c["methods"]]
check("provider keys auto-activate CMI", "CMI" in codes, True)
s, o6 = call("customer", "POST", "/api/orders/mine", {"items": [{"productVariantId": cat["id"], "quantity": 1}]}); oid6 = (o6.get("order") or o6)["id"]
s, pcm = call("customer", "POST", "/api/payments/intents", {"orderId": oid6, "method": "CMI"}); check("cmi intent created", (s, pcm["method"]), (201, "CMI"))
s, sess = call("customer", "POST", f"/api/payments/{pcm['id']}/cmi-session"); check("cmi-session returns the hosted-page form with HASH", (s, "gatewayUrl" in sess and bool(sess["fields"].get("HASH"))), (200, True))
f = sess["fields"]
check("cmi form targets the real CMI gateway", sess["gatewayUrl"].startswith("https://payment.cmi.co.ma/"), True)
check("cmi form carries MAD currency + payment id", (f.get("currency"), f.get("oid")), ("504", pcm["id"]))
check("java HASH matches an independent python implementation", cmi_hash(f), f["HASH"])
check("operator cannot create a cmi session", call("operator1", "POST", f"/api/payments/{pcm['id']}/cmi-session")[0], 403)
cb = {"oid": pcm["id"], "amount": f["amount"], "ProcReturnCode": "00", "transId": "TX-CMI-1", "clientid": f["clientid"], "rnd": f["rnd"]}; cb["HASH"] = cmi_hash(cb)
badcb = dict(cb); badcb["ProcReturnCode"] = "05"; badcb["HASH"] = cmi_hash(badcb)
check("callback with wrong hash refused", call(None, "POST", "/api/payments/callback/cmi", raw=urllib.parse.urlencode({**cb, "HASH": "AAAA"}).encode(), hdr={"Content-Type": "application/x-www-form-urlencoded"})[0], 401)
check("callback without hash refused", call(None, "POST", "/api/payments/callback/cmi", raw=urllib.parse.urlencode({k: v for k, v in cb.items() if k != "HASH"}).encode(), hdr={"Content-Type": "application/x-www-form-urlencoded"})[0], 401)
check("callback with a different amount refused", call(None, "POST", "/api/payments/callback/cmi", raw=urllib.parse.urlencode({**{**cb, "amount": "0.01"}, "HASH": cmi_hash({**cb, "amount": "0.01"})}).encode(), hdr={"Content-Type": "application/x-www-form-urlencoded"})[0], 409)
s, r = call(None, "POST", "/api/payments/callback/cmi", raw=urllib.parse.urlencode(cb).encode(), hdr={"Content-Type": "application/x-www-form-urlencoded"})
check("signed approved callback accepted (anonymous, like the real CMI server)", s, 200)
check("payment marked SUCCEEDED by the callback", call("customer", "GET", f"/api/payments/mine")[1] and [x for x in call("customer", "GET", "/api/payments/mine")[1] if x["id"] == pcm["id"]][0]["status"], "SUCCEEDED")
check("replayed failed event after paid stays SUCCEEDED", call(None, "POST", "/api/payments/callback/cmi", raw=urllib.parse.urlencode(badcb).encode(), hdr={"Content-Type": "application/x-www-form-urlencoded"})[0], 200)
check("still SUCCEEDED after the replay", [x for x in call("customer", "GET", "/api/payments/mine")[1] if x["id"] == pcm["id"]][0]["status"], "SUCCEEDED")
s, o7 = call("customer", "POST", "/api/orders/mine", {"items": [{"productVariantId": cat["id"], "quantity": 1}]}); oid7 = (o7.get("order") or o7)["id"]
s, pcm2 = call("customer", "POST", "/api/payments/intents", {"orderId": oid7, "method": "CMI"})
cb2 = {"oid": pcm2["id"], "amount": str(pcm2["amount"]), "ProcReturnCode": "05", "ErrMsg": "Do not honour", "clientid": f["clientid"], "rnd": "x"}; cb2["HASH"] = cmi_hash(cb2)
s, r = call(None, "POST", "/api/payments/callback/cmi", raw=urllib.parse.urlencode(cb2).encode(), hdr={"Content-Type": "application/x-www-form-urlencoded"})
check("signed declined callback accepted", s, 200)
check("declined payment FAILED with the CMI reason", [x for x in call("customer", "GET", "/api/payments/mine")[1] if x["id"] == pcm2["id"]][0]["failureReason"].startswith("CMI : Do not honour"), True)
print(f"\n{sum(R)}/{len(R)} passed"); sys.exit(0 if all(R) else 1)
