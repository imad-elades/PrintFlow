#!/usr/bin/env python3
"""Seeds 3 demo machines with 24 recent telemetry points through the gateway (needs TOKEN_FILE, GATEWAY_URL)."""
import json, urllib.request, math, datetime, random, os
T = json.load(open(os.environ["TOKEN_FILE"])); GW = os.getenv("GATEWAY_URL", "http://localhost:8080")
def api(u, m, p, b=None):
    r = urllib.request.Request(GW + p, method=m, data=json.dumps(b).encode() if b is not None else None, headers={'Authorization': 'Bearer ' + T[u], 'Content-Type': 'application/json'})
    try:
        with urllib.request.urlopen(r, timeout=20) as x: return x.status, json.loads(x.read() or b'null')
    except urllib.error.HTTPError as e: return e.code, e.read().decode()[:150]
names = [('M-DTF-01', 'Epson DTF A', 'DTF'), ('M-SUB-02', 'Sublimation B', 'SUBLIMATION'), ('M-PRESS-03', 'Presse C', 'HEAT_PRESS')]
st, ms = api('maintenance', 'GET', '/api/machines?size=100'); have = {m['code'] for m in ms['content']}
for c, n, t in names:
    if c not in have: print('create', c, api('maintenance', 'POST', '/api/machines', {'code': c, 'name': n, 'type': t})[0])
st, ms = api('maintenance', 'GET', '/api/machines?size=100'); ms = [m for m in ms['content'] if m['code'] in {x[0] for x in names}]
now = datetime.datetime.utcnow()
for i, m in enumerate(ms):
    for k in range(24):
        ts = (now - datetime.timedelta(seconds=(23 - k) * 5)).strftime('%Y-%m-%dT%H:%M:%S.000Z')
        status = 'ERROR' if (m['code'] == 'M-PRESS-03' and k > 20) else 'RUNNING'
        r = api('maintenance', 'POST', '/api/telemetry', {'machineId': m['id'], 'status': status, 'temperature': round(60 + 10 * math.sin(k / 3 + i) + random.random() * 3, 1), 'counter': 100 * i + k * 7, 'speed': 1.1, 'cycleTimeSeconds': 32, 'recordedAt': ts})
    print(m['code'], r[0])
