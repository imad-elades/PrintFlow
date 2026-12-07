#!/usr/bin/env python3
"""Workshop simulator server (stdlib only). Serves the static simulator and bridges it to the twin-site.

The browser runs the simulation. Every few seconds it POSTs the machine states to /api/sync; this server forwards them
to the twin-site (POST /api/set), which pushes them to PrintFlow (/api/telemetry), so the 3D twin, alerts and the mobile app follow.
Env: PORT(8200) BIND(127.0.0.1) TWIN_URL(http://127.0.0.1:8100) TWIN_KEY(X-Twin-Key of the twin-site, stays on the server, never sent to the browser)
Only machine codes present in the config file may be forwarded."""
import json, os, urllib.request, urllib.error
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

HERE = os.path.dirname(os.path.abspath(__file__))
PORT = int(os.getenv("PORT", "8200")); BIND = os.getenv("BIND", "127.0.0.1")
TWIN = os.getenv("TWIN_URL", "http://127.0.0.1:8100").rstrip("/"); KEY = os.getenv("TWIN_KEY", "")
STATUSES = {"IDLE", "RUNNING", "STOPPED", "ERROR", "MAINTENANCE"}
FILES = {"/": ("index.html", "text/html; charset=utf-8"), "/index.html": ("index.html", "text/html; charset=utf-8"), "/engine.js": ("engine.js", "text/javascript; charset=utf-8"),
         "/workshop.config.json": ("workshop.config.json", "application/json; charset=utf-8")}

def allowed_codes():
    with open(os.path.join(HERE, "workshop.config.json"), encoding="utf-8") as f:
        return {s["code"] for s in json.load(f)["stations"] if s.get("type") != "MANUAL"}

def clean(m):
    """Validate one machine state coming from the browser; returns the body for the twin-site or raises ValueError."""
    if m.get("code") not in allowed_codes(): raise ValueError("machine inconnue: %r" % m.get("code"))
    if m.get("status") not in STATUSES: raise ValueError("statut invalide")
    body = {"code": m["code"], "manual": True, "status": m["status"]}
    for k, lo, hi in (("temperature", -50, 400), ("speed", 0, 100000), ("counter", 0, 10**9), ("cycleTimeSeconds", 0, 100000)):
        v = float(m[k]); 
        if not (lo <= v <= hi) or v != v: raise ValueError(k + " hors limites")
        body[k] = int(v) if k == "counter" else v
    body["metrics"] = {str(k): float(v) for k, v in (m.get("metrics") or {}).items() if isinstance(v, (int, float))}
    return body

def twin(path, body=None):
    req = urllib.request.Request(TWIN + path, method="POST" if body is not None else "GET", data=json.dumps(body).encode() if body is not None else None,
                                 headers={"Content-Type": "application/json", **({"X-Twin-Key": KEY} if KEY else {})})
    with urllib.request.urlopen(req, timeout=8) as r: return json.loads(r.read() or b"null")

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def send(self, code, body, ctype="application/json"):
        b = body if isinstance(body, bytes) else json.dumps(body).encode()
        self.send_response(code); self.send_header("Content-Type", ctype); self.send_header("Content-Length", str(len(b))); self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff"); self.end_headers(); self.wfile.write(b)
    def do_GET(self):
        self.path = self.path.split('?', 1)[0]
        if self.path in FILES:
            name, ct = FILES[self.path]; return self.send(200, open(os.path.join(HERE, name), "rb").read(), ct)
        if self.path == "/api/twin-view":   # what PrintFlow itself stored (proof of the link)
            try: return self.send(200, twin("/api/app-view"))
            except Exception as e: return self.send(502, {"error": str(e)[:160]})
        if self.path == "/health": return self.send(200, {"ok": True, "twin": TWIN})
        self.send(404, {"error": "not found"})
    def do_POST(self):
        n = int(self.headers.get("Content-Length") or 0)
        if n > 200_000: return self.send(413, {"error": "trop gros"})
        try: b = json.loads(self.rfile.read(n) or b"{}")
        except Exception: return self.send(400, {"error": "json invalide"})
        try:
            if self.path == "/api/sync":
                bodies = [clean(m) for m in (b.get("machines") or [])]
                for body in bodies: twin("/api/set", body)
                return self.send(200, {"ok": True, "sent": len(bodies)})
            if self.path == "/api/release":   # give control back to the twin-site's own automatic simulation
                for c in allowed_codes(): twin("/api/set", {"code": c, "manual": False})
                return self.send(200, {"ok": True})
        except ValueError as e: return self.send(400, {"error": str(e)})
        except Exception as e: return self.send(502, {"error": "twin-site injoignable ou a refusé: " + str(e)[:160]})
        self.send(404, {"error": "not found"})

if __name__ == "__main__":
    print(f"Workshop simulator on http://{BIND}:{PORT} -> twin-site {TWIN}", flush=True)
    ThreadingHTTPServer((BIND, PORT), H).serve_forever()
