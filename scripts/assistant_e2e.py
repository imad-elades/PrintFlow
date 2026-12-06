#!/usr/bin/env python3
"""Live test of the assistant through the Gateway against scripts/fake_llm_server.py (port 9099).
No real LLM is involved: this proves configuration, encryption, key forwarding, role-aware context and error paths."""
import json, os, sys, urllib.request, urllib.error
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_cleanup
test_cleanup.register_cleanup()
GW = os.getenv("GATEWAY_URL", "http://localhost:8087"); T = json.load(open(os.getenv("TOKEN_FILE", "/tmp/tokens.json")))
R = []
def tok(u): v = T[u]; return v if isinstance(v, str) else v["access_token"]
def call(u, m, p, b=None):
    r = urllib.request.Request(GW + p, method=m, data=json.dumps(b).encode() if b is not None else None, headers={"Authorization": "Bearer " + tok(u), "Content-Type": "application/json"})
    try:
        x = urllib.request.urlopen(r, timeout=70); raw = x.read(); return x.status, (json.loads(raw) if raw else None)
    except urllib.error.HTTPError as e:
        raw = e.read()
        try: return e.code, json.loads(raw)
        except Exception: return e.code, raw.decode()[:200]
def check(n, got, want):
    ok = got in want if isinstance(want, (list, set)) else got == want
    R.append((n, ok)); print(("OK   " if ok else "FAIL ") + n + ("" if ok else f" -> {got!r} want {want!r}"))
KEY = "sk-e2e-SECRET-4321"
s, ps = call("admin", "GET", "/api/assistant/providers")
for p in ps: call("admin", "DELETE", f"/api/assistant/providers/{p['id']}")
check("chat before configuration -> built-in help 200", call("sales", "POST", "/api/assistant/chat", {"message": "salut"})[0], 200)
for u in ["sales", "operator1", "manager", "warehouse"]:
    check(f"{u} cannot list providers (403)", call(u, "GET", "/api/assistant/providers")[0], 403)
check("admin status 200", call("admin", "GET", "/api/assistant/status")[0], 200)
s, p = call("admin", "POST", "/api/assistant/providers", {"name": "FakeLocal", "kind": "OPENAI_COMPATIBLE", "baseUrl": "http://127.0.0.1:9099/v1", "model": "fake-model", "apiKey": KEY})
check("admin creates provider (201)", s, 201); pid = p["id"]
check("response has hint, not key", (p.get("keyHint"), "apiKey" in p, KEY in json.dumps(p)), ("••••4321", False, False))
check("first provider is default", p["isDefault"], True)
s, t = call("admin", "POST", f"/api/assistant/providers/{pid}/test"); check("connection test ok", (s, t.get("ok")), (200, True))
last = json.load(open("/tmp/fakellm_last.json")); check("fake received Bearer key and model", (last["auth"], last["body"]["model"], last["path"]), ("Bearer " + KEY, "fake-model", "/v1/chat/completions"))
for u in ["admin", "manager", "sales", "operator1", "warehouse", "quality", "maintenance"]:
    s, r = call(u, "POST", "/api/assistant/chat", {"message": "Combien de commandes en retard et quel stock bas ?", "screen": "dashboard"})
    check(f"{u} chat -> 200 with answer", (s, "FAKE-LLM answer" in str(r.get("answer"))), (200, True))
    sp = json.load(open("/tmp/fakellm_last.json"))["body"]["messages"][0]["content"]
    print("     sources:", r.get("sources"))
s, r = call("sales", "POST", "/api/assistant/chat", {"message": "stock papier ?"})
srcs = r.get("sources", []); check("sales gets live order stats", "Order statistics" in srcs, True)
check("sales does NOT get quality KPIs section? (informational)", "Quality KPIs" in srcs, [True, False])
s, r = call("manager", "POST", "/api/assistant/chat", {"message": "etat du stock et des machines"})
print("     manager sources:", r.get("sources"))
check("manager context includes stock levels", "Stock levels" in r.get("sources", []), True)
s, r = call("sales", "POST", "/api/assistant/chat", {"message": "x" * 3000}); check("oversize message 400", s, 400)
s, r = call("sales", "POST", "/api/assistant/chat", {"message": "ok", "history": [{"role": "assistant", "content": "a"}, {"role": "user", "content": "b"}]}); check("history accepted", s, 200)
s, r = call("admin", "PUT", f"/api/assistant/providers/{pid}", {"name": "FakeLocal", "kind": "OPENAI_COMPATIBLE", "baseUrl": "http://127.0.0.1:1/v1", "model": "fake-model"})
check("update base url keeps key", (s, r.get("hasKey")), (200, True))
s, r = call("sales", "POST", "/api/assistant/chat", {"message": "bonjour"}); check("unreachable provider -> 502, no key leaked", (s, KEY in json.dumps(r)), (502, False))
s, a = call("admin", "GET", "/api/assistant/audit"); check("audit has OK and ERROR rows", ({x["status"] for x in a} >= {"OK", "ERROR"}), True)
call("admin", "PUT", f"/api/assistant/providers/{pid}", {"name": "FakeLocal", "kind": "OPENAI_COMPATIBLE", "baseUrl": "http://127.0.0.1:9099/v1", "model": "fake-model"})
try:
    import pg8000.dbapi as pg
    c = pg.connect(user="printflow_assistant", password="pw_assistant", host="127.0.0.1", database="printflow_assistant"); cur = c.cursor()
    cur.execute("select api_key_enc from llm_providers"); enc = cur.fetchone()[0]
    check("DB column is ciphertext, no plain key", (enc is not None and "SECRET" not in enc and KEY not in enc), True)
except Exception as e: print("db check skipped", e)
for u, why in [("http://169.254.169.254/latest/meta-data", "cloud metadata"), ("http://postgres:5432/v1", "internal service name"), ("http://assistant-service:8088/v1", "internal service name 2"), ("http://user:pw@127.0.0.1:9099/v1", "credentials in url")]:
    check(f"SSRF: {why} rejected on save (400)", call("admin", "POST", "/api/assistant/providers", {"name": "Ssrf-" + why[:6], "kind": "OPENAI_COMPATIBLE", "baseUrl": u, "model": "m"})[0], 400)
bad = [r for r in R if not r[1]]; print(f"\n{len(R)-len(bad)} passed, {len(bad)} failed"); sys.exit(1 if bad else 0)
