#!/usr/bin/env python3
"""Push realistic telemetry for every machine through the HTTP ingestion endpoint (admin token from the KC stub).
Deterministic (seed 7). Usage: python3 ops/seed_telemetry.py [ticks]"""
import json, os, random, sys, urllib.parse, urllib.request
from datetime import datetime, timedelta, timezone
GW, KC = "http://localhost:8087", "http://localhost:9080"
SPEC = {"DTF": (55.0, 32.0), "DRYER": (160.0, 90.0), "PRESS": (170.0, 25.0)}
d = urllib.parse.urlencode({"grant_type": "password", "client_id": "printflow-cli", "username": "admin", "password": "Demo-Pass-2026!"}).encode()
tok = json.load(urllib.request.urlopen(urllib.request.Request(KC + "/realms/PRINTFLOW/protocol/openid-connect/token", data=d)))["access_token"]
H = {"Authorization": "Bearer " + tok, "Content-Type": "application/json"}
def call(m, u, body=None):
    r = urllib.request.Request(GW + u, method=m, headers=H, data=json.dumps(body).encode() if body is not None else None)
    return json.load(urllib.request.urlopen(r)) if m == "GET" else urllib.request.urlopen(r).status
ticks = int(sys.argv[1]) if len(sys.argv) > 1 else 12
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "iot-simulator"))
import simulator as sim
sim.TRANSITIONS = {k: [] for k in sim.TRANSITIONS}      # fixed states: RUNNING, except the last tick of the dryer
rng = random.Random(7)
machines = call("GET", "/api/machines?size=100")["content"]
spec = {m["code"]: m for m in sim.MACHINES}
now = datetime.now(timezone.utc)
n = 0
for m in machines:
    if m["code"] not in spec: continue   # leftover/test machines
    sm = sim.Machine(spec[m["code"]], random.Random(rng.random()))
    sm.counter = rng.randint(100, 900)
    if m["code"] == "M-DTF-02": sm.ink["inkW"] = 16.0      # demo: one low white ink so the alarm shows
    for i in range(ticks):
        last = i == ticks - 1
        sm.status = "IDLE" if (m["code"] == "M-PRESS-01" and last) else "RUNNING"
        p = sm.tick(60.0)
        ts = (now - timedelta(minutes=(ticks - 1 - i))).strftime("%Y-%m-%dT%H:%M:%SZ")
        n += call("POST", "/api/telemetry", {"machineId": m["id"], "recordedAt": ts, "status": p["status"], "temperature": p["temperature"], "counter": p["counter"], "speed": p["speed"], "cycleTimeSeconds": p["cycleTimeSeconds"], "metrics": p["metrics"]}) == 202
print("telemetry points pushed:", n)
