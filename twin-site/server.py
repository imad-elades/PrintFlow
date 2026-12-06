#!/usr/bin/env python3
"""PrintFlow Twin Site: standalone website of the workshop (digital twin).
You change machine values / inject faults here; the site pushes them to PrintFlow through the gateway
(POST /api/telemetry), so Atelier live, the 3D twin, alerts and the mobile app show them within seconds.
Stdlib only. Env: PORT(8100) PF_GATEWAY PF_KEYCLOAK PF_REALM PF_CLIENT PF_USER PF_PASSWORD TWIN_ADMIN_KEY(optional, protects writes)
Machines must already exist in PrintFlow (RG10)."""
import json, os, random, threading, time, urllib.parse, urllib.request, hmac
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from datetime import datetime, timezone
import simulator as sim
import workshop

GW = os.getenv("PF_GATEWAY", "http://localhost:8087"); KC = os.getenv("PF_KEYCLOAK", "http://localhost:9080")
REALM = os.getenv("PF_REALM", "PRINTFLOW"); CLIENT = os.getenv("PF_CLIENT", "printflow-cli")
USER = os.getenv("PF_USER", "admin"); PWD = os.getenv("PF_PASSWORD", ""); KEY = os.getenv("TWIN_ADMIN_KEY", "")
PORT = int(os.getenv("PORT", "8100")); INTERVAL = float(os.getenv("TWIN_INTERVAL", "3"))
APP_URL = os.getenv("PF_APP_URL", "")
LOCK = threading.RLock()
S = {"machines": {}, "ids": {}, "sim": True, "last_push": None, "last_error": None, "pushed": 0, "token": None, "token_exp": 0, "app": {}}
STATUSES = ["IDLE", "RUNNING", "STOPPED", "ERROR", "MAINTENANCE"]

def token():
    if S["token"] and time.time() < S["token_exp"] - 20: return S["token"]
    d = urllib.parse.urlencode({"grant_type": "password", "client_id": CLIENT, "username": USER, "password": PWD}).encode()
    j = json.load(urllib.request.urlopen(urllib.request.Request(f"{KC}/realms/{REALM}/protocol/openid-connect/token", data=d), timeout=10))
    S["token"], S["token_exp"] = j["access_token"], time.time() + j.get("expires_in", 300); return S["token"]

def api(method, path, body=None):
    for attempt in (0, 1):
        r = urllib.request.Request(GW + path, method=method, data=json.dumps(body).encode() if body is not None else None,
                                   headers={"Authorization": "Bearer " + token(), "Content-Type": "application/json"})
        try:
            with urllib.request.urlopen(r, timeout=10) as x:
                raw = x.read(); return json.loads(raw) if raw else None
        except urllib.error.HTTPError as e:
            if e.code == 401 and attempt == 0: S["token"] = None; continue
            raise

def load_machines():
    rng = random.Random(42)
    specs = {m["code"]: m for m in sim.MACHINES}
    for m in api("GET", "/api/machines?size=200")["content"]:
        c = m["code"]; S["ids"][c] = m["id"]
        if c not in S["machines"]:
            spec = specs.get(c) or {"code": c, "type": (m.get("type") or "DTF").upper() if (m.get("type") or "").upper() in sim.POWER_KW else "DTF", "base_temp": 55.0, "cycle": 32.0}
            S["machines"][c] = {"obj": sim.Machine(spec, random.Random(rng.random())), "name": m.get("name", c), "type": spec["type"], "manual": False, "ov": {}, "metric_ov": {}, "last": None}

def payload(c):
    st = S["machines"][c]; mo = st["obj"]
    if st["manual"] and "counter" in st["ov"]: mo.counter = int(st["ov"]["counter"])
    p = mo.tick(INTERVAL)
    if st["manual"]:
        ov = st["ov"]
        for k in ("status", "temperature", "speed", "counter", "cycleTimeSeconds"):
            if k in ov: p[k] = ov[k]
        if p["status"] != "RUNNING" and "speed" not in ov: p["speed"] = 0.0
        p["metrics"].update(st["metric_ov"])
        mo.status = p["status"]
    p["recordedAt"] = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.%f")[:-3] + "Z"
    return p

def push_one(c):
    p = payload(c)
    api("POST", "/api/telemetry", {"machineId": S["ids"][c], "recordedAt": p["recordedAt"], "status": p["status"], "temperature": p["temperature"],
        "counter": p["counter"], "speed": p["speed"], "cycleTimeSeconds": p["cycleTimeSeconds"], "metrics": p["metrics"]})
    S["machines"][c]["last"] = p; S["pushed"] += 1; S["last_push"] = p["recordedAt"]

def loop():
    while True:
        try:
            with LOCK:
                if not S["machines"]: load_machines()
                for c in list(S["machines"]):
                    st = S["machines"][c]
                    if S["sim"] or st["manual"]:
                        push_one(c)
                S["last_error"] = None
        except Exception as e:
            S["last_error"] = str(e)[:200]
        time.sleep(INTERVAL)

def app_view():
    """What PrintFlow itself reports (proves the link): latest telemetry as stored by the app."""
    out = {}
    for c, mid in S["ids"].items():
        try:
            t = api("GET", f"/api/machines/{mid}/telemetry/latest")
            out[c] = {"status": t["status"], "temperature": t["temperature"], "counter": t["counter"], "recordedAt": t["recordedAt"]}
        except Exception as e: out[c] = {"error": str(e)[:60]}
    return out

def state():
    with LOCK:
        ms = []
        for c, st in S["machines"].items():
            ms.append({"code": c, "name": st["name"], "type": st["type"], "manual": st["manual"], "overrides": st["ov"], "metricOverrides": st["metric_ov"], "last": st["last"]})
        return {"sim": S["sim"], "machines": ms, "lastPush": S["last_push"], "lastError": S["last_error"], "pushed": S["pushed"], "gateway": GW, "appUrl": APP_URL, "protected": bool(KEY)}

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def send(self, code, body, ctype="application/json"):
        b = body if isinstance(body, bytes) else json.dumps(body).encode()
        self.send_response(code); self.send_header("Content-Type", ctype); self.send_header("Content-Length", str(len(b))); self.send_header("Cache-Control", "no-store"); self.end_headers(); self.wfile.write(b)
    def authed(self): return not KEY or hmac.compare_digest(self.headers.get("X-Twin-Key", ""), KEY)
    def do_GET(self):
        if self.path in ("/", "/index.html"):
            return self.send(200, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "index.html"), "rb").read(), "text/html; charset=utf-8")
        if self.path == "/api/state": return self.send(200, state())
        if self.path == "/api/app-view":
            try: return self.send(200, app_view())
            except Exception as e: return self.send(502, {"error": str(e)[:200]})
        if self.path == "/workshop": return self.send(200, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "workshop.html"), "rb").read(), "text/html; charset=utf-8")
        if self.path == "/api/workshop":
            try: return self.send(200, workshop.snapshot(api))
            except Exception as e: return self.send(502, {"error": str(e)[:200]})
        if self.path == "/health": return self.send(200, {"ok": True})
        self.send(404, {"error": "not found"})
    def do_POST(self):
        if not self.authed(): return self.send(401, {"error": "clé requise (X-Twin-Key)"})
        n = int(self.headers.get("Content-Length") or 0)
        try: b = json.loads(self.rfile.read(n) or b"{}")
        except Exception: return self.send(400, {"error": "json invalide"})
        with LOCK:
            try:
                if self.path == "/api/sim": S["sim"] = bool(b.get("on")); return self.send(200, {"sim": S["sim"]})
                if self.path == "/api/play":
                    try: return self.send(200, {"ok": True, "message": workshop.play(api, b.get("scenario"), b.get("params") or {})})
                    except ValueError as e: return self.send(400, {"error": str(e)})
                    except urllib.error.HTTPError as e:
                        return self.send(409, {"error": "PrintFlow a refusé : " + (e.read().decode()[:200] if hasattr(e, "read") else str(e))})
                if self.path == "/api/reload": load_machines(); return self.send(200, {"machines": len(S["machines"])})
                c = b.get("code"); st = S["machines"].get(c)
                if not st: return self.send(404, {"error": "machine inconnue"})
                if self.path == "/api/set":
                    st["manual"] = bool(b.get("manual", True)); ov = st["ov"]
                    for k in ("status", "temperature", "speed", "counter", "cycleTimeSeconds"):
                        if k in b and b[k] is not None:
                            if k == "status" and b[k] not in STATUSES: return self.send(400, {"error": "statut invalide"})
                            ov[k] = b[k] if k == "status" else float(b[k]) if k != "counter" else int(b[k])
                    for k, v in (b.get("metrics") or {}).items(): st["metric_ov"][k] = float(v)
                    if not st["manual"]: st["ov"], st["metric_ov"] = {}, {}
                    push_one(c); return self.send(200, {"ok": True})
                if self.path == "/api/fault":
                    kind = b.get("kind"); st["manual"] = True
                    base = st["obj"].base_temp
                    if kind == "overheat": st["ov"].update({"status": "ERROR", "temperature": base + 35})
                    elif kind == "stop": st["ov"].update({"status": "STOPPED"})
                    elif kind == "ink_low": st["metric_ov"].update({"inkW": 4.0, "inkK": 9.0})
                    elif kind == "vibration": st["metric_ov"].update({"vibrationMms": 6.5})
                    elif kind == "clear": st["manual"] = False; st["ov"], st["metric_ov"] = {}, {}
                    else: return self.send(400, {"error": "panne inconnue"})
                    push_one(c); return self.send(200, {"ok": True})
            except Exception as e: return self.send(502, {"error": str(e)[:200]})
        self.send(404, {"error": "not found"})

if __name__ == "__main__":
    if PWD and not KEY and os.getenv("TWIN_ALLOW_OPEN") != "1":
        raise SystemExit("Refus de démarrer: PF_PASSWORD est défini mais TWIN_ADMIN_KEY est vide, n'importe qui pourrait écrire dans PrintFlow. "
                         "Définissez TWIN_ADMIN_KEY, ou TWIN_ALLOW_OPEN=1 pour une démo locale uniquement.")
    threading.Thread(target=loop, daemon=True).start()
    print(f"Twin site on :{PORT} -> {GW}", flush=True)
    ThreadingHTTPServer(("0.0.0.0", PORT), H).serve_forever()
