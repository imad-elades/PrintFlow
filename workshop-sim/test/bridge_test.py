"""Bridge test: fake twin-site records what workshop-sim forwards. Run: python3 test/bridge_test.py"""
import json, os, subprocess, sys, threading, time, urllib.request, urllib.error
from http.server import BaseHTTPRequestHandler, HTTPServer
got = []
class Fake(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_POST(self):
        b = json.loads(self.rfile.read(int(self.headers["Content-Length"]))); got.append((self.path, b, self.headers.get("X-Twin-Key")))
        self.send_response(200); self.send_header("Content-Type", "application/json"); self.end_headers(); self.wfile.write(b'{"ok":true}')
    def do_GET(self):
        self.send_response(200); self.send_header("Content-Type", "application/json"); self.end_headers(); self.wfile.write(b'{"M-DTF-01":{"status":"RUNNING","temperature":55.0,"counter":3}}')
srv = HTTPServer(("127.0.0.1", 8199), Fake); threading.Thread(target=srv.serve_forever, daemon=True).start()
env = dict(os.environ, PORT="8201", TWIN_URL="http://127.0.0.1:8199", TWIN_KEY="secret-k")
p = subprocess.Popen([sys.executable, os.path.join(os.path.dirname(__file__), "..", "server.py")], env=env); time.sleep(1)
def post(path, body):
    try:
        r = urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8201" + path, data=json.dumps(body).encode(), method="POST"), timeout=5); return r.status, json.loads(r.read())
    except urllib.error.HTTPError as e: return e.code, json.loads(e.read())
try:
    ok = {"code": "M-DTF-01", "status": "RUNNING", "temperature": 55.2, "speed": 112.5, "counter": 7, "cycleTimeSeconds": 32, "metrics": {"inkK": 80.1, "powerKw": 1.1}}
    s, j = post("/api/sync", {"machines": [ok]}); assert s == 200 and j["sent"] == 1, (s, j)
    path, body, key = got[-1]; assert path == "/api/set" and body["manual"] is True and body["code"] == "M-DTF-01" and body["counter"] == 7 and body["metrics"]["inkK"] == 80.1 and key == "secret-k"
    n = len(got)
    for bad in ({**ok, "code": "QC-01"}, {**ok, "code": "EVIL"}, {**ok, "status": "EXPLODED"}, {**ok, "temperature": 9999}, {**ok, "counter": -1}):
        s, j = post("/api/sync", {"machines": [bad]}); assert s == 400, (bad, s)
    assert len(got) == n, "invalid payloads must not reach the twin-site"
    s, j = post("/api/release", {}); assert s == 200 and sum(1 for g in got if g[1].get("manual") is False) == 4
    v = json.load(urllib.request.urlopen("http://127.0.0.1:8201/api/twin-view")); assert v["M-DTF-01"]["counter"] == 3
    assert b"secret-k" not in urllib.request.urlopen("http://127.0.0.1:8201/").read()
    print("bridge tests passed")
finally: p.terminate()
