#!/usr/bin/env python3
"""Seeds reference data and sample demo operations through the Gateway (idempotent)."""
import datetime
import json
import math
import os
import sys
import urllib.error
import urllib.parse
import urllib.request

for _env_rel in (".env", os.path.join("ops", "dev.env")):
    _env_path = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), _env_rel)
    if os.path.isfile(_env_path):
        with open(_env_path, encoding="utf-8") as _fh:
            for _raw in _fh:
                _line = _raw.strip()
                if _line and not _line.startswith("#") and "=" in _line:
                    _k, _v = _line.split("=", 1)
                    _v = _v.strip()
                    if len(_v) >= 2 and _v[0] == _v[-1] and _v[0] in ("'", '"'):
                        _v = _v[1:-1]
                    os.environ.setdefault(_k.strip(), _v)
        break

KC = os.getenv("KEYCLOAK_URL", "http://localhost:9080")
GW = os.getenv("GATEWAY_URL", "http://localhost:8080")
PWD = os.getenv("DEMO_PASSWORD") or sys.exit("DEMO_PASSWORD is required")
T = {}


def tok(u):
    if u not in T:
        d = urllib.parse.urlencode({"grant_type": "password", "client_id": "printflow-cli", "username": u, "password": PWD}).encode()
        T[u] = json.load(urllib.request.urlopen(urllib.request.Request(f"{KC}/realms/PRINTFLOW/protocol/openid-connect/token", data=d)))["access_token"]
    return T[u]


def req(u, method, path, body=None, ignore_conflict=True):
    r = urllib.request.Request(
        GW + path,
        method=method,
        data=json.dumps(body).encode() if body is not None else None,
        headers={"Content-Type": "application/json", "Authorization": "Bearer " + tok(u)},
    )
    try:
        with urllib.request.urlopen(r, timeout=20) as resp:
            raw = resp.read()
            return json.loads(raw) if raw else None
    except urllib.error.HTTPError as e:
        if ignore_conflict and e.code == 409:
            if body:
                print("  exists:", path, body.get("code") or body.get("sku") or body.get("reference") or body.get("customerCode") or "")
            return None
        raise RuntimeError(f"{method} {path} as {u} -> HTTP {e.code}: {e.read().decode(errors='ignore')[:200]}") from e


def post(u, path, body):
    return req(u, "POST", path, body, ignore_conflict=True)


def get(u, path):
    return req(u, "GET", path, None, ignore_conflict=False)


# 1. Reference machines & workstations
for code, name, typ in [
    ("M-DTF-01", "Imprimante DTF 1", "DTF"),
    ("M-DTF-02", "Imprimante DTF 2", "DTF"),
    ("M-DRY-01", "Four de sechage", "DRYER"),
    ("M-PRESS-01", "Presse a chaud", "PRESS"),
]:
    post("maintenance", "/api/machines", {"code": code, "name": name, "type": typ})

for code, name, m in [
    ("WS-PREP", "Poste preparation", None),
    ("WS-DTF-1", "Poste impression DTF 1", "M-DTF-01"),
    ("WS-DRY", "Poste sechage", "M-DRY-01"),
    ("WS-QC", "Poste controle", None),
    ("WS-PACK", "Poste emballage", None),
]:
    post("prodmanager", "/api/workstations", {"code": code, "name": name, "machineCode": m})

# 2. Reference materials (includes INK-WHITE-1L below threshold for demo low-stock alert)
mats = [
    ("TSHIRT-WHT-M", "T-shirt blanc M", "BLANK_GARMENT", "pcs", 50, 800),
    ("TSHIRT-BLK-L", "T-shirt noir L", "BLANK_GARMENT", "pcs", 50, 600),
    ("INK-CMYK-1L", "Encre DTF CMYK 1L", "INK", "L", 5, 40),
    ("INK-WHITE-1L", "Encre DTF Blanche 1L", "INK", "L", 10, 6),
    ("FILM-DTF-ROLL", "Film DTF rouleau", "FILM", "roll", 3, 20),
    ("POWDER-1KG", "Poudre adhesive 1kg", "POWDER", "kg", 5, 30),
    ("BAG-PACK", "Sachet emballage", "PACKAGING", "pcs", 100, 2000),
]
for sku, name, cat, unit, mn, qty in mats:
    m = post("warehouse", "/api/materials", {"sku": sku, "name": name, "category": cat, "unit": unit, "minThreshold": mn})
    if m:
        post("warehouse", "/api/stock-movements", {"materialId": m["id"], "type": "RECEIPT", "quantity": qty, "reason": "Opening stock"})

# 3. Catalog products & variants
CATALOG = [
    ("TS-180", "T-shirt coton 180g", "TSHIRT", 45, ("S", "M", "L", "XL"), ("Blanc", "Noir", "Bleu", "Rouge", "Gris")),
    ("HD-320", "Hoodie 320g", "HOODIE", 120, ("S", "M", "L", "XL"), ("Blanc", "Noir", "Marine", "Gris")),
    ("PL-220", "Polo piquet 220g", "POLO", 70, ("S", "M", "L", "XL"), ("Blanc", "Noir", "Marine", "Rouge")),
    ("WW-240", "Veste de travail 240g", "WORKWEAR", 150, ("M", "L", "XL"), ("Marine", "Noir", "Orange")),
    ("CP-100", "Casquette coton", "CAP", 30, ("Unique",), ("Noir", "Blanc", "Marine", "Rouge", "Beige")),
    ("TB-140", "Tote bag coton 140g", "TOTE", 25, ("Unique",), ("Beige", "Noir", "Blanc")),
    ("FB-150", "Tissu coton imprime au metre", "FABRIC", 60, ("1m", "5m", "10m"), ("Blanc", "Beige")),
]
for ref, name, cat, price, sizes, colors in CATALOG:
    p = post("sales", "/api/products", {"reference": ref, "name": name, "category": cat, "basePrice": price})
    if p:
        for size in sizes:
            for color in colors:
                post("sales", "/api/product-variants", {"productId": p["id"], "sku": f"{ref}-{size}-{color[:3].upper()}", "size": size, "color": color, "extraPrice": 3 if size == "XL" else 0})

# 4. Demo customer
post("sales", "/api/customers", {"customerCode": "C-DEMO", "type": "BUSINESS", "displayName": "Demo Textile SARL", "email": "customer@printflow.test", "ice": "001234567000089"})

# 5. Demo operational data (idempotent by [DEMO] note marker)
customers = get("sales", "/api/customers?size=100").get("content", [])
demo_cust = next((c for c in customers if c.get("customerCode") == "C-DEMO"), None)
variants = get("sales", "/api/product-variants?size=20").get("content", [])
materials = get("warehouse", "/api/materials?size=50").get("content", [])
tshirt_mat = next((m for m in materials if m.get("sku") == "TSHIRT-WHT-M"), None)

if demo_cust and variants:
    artworks = get("sales", "/api/artworks?size=50").get("content", [])
    demo_art = next((a for a in artworks if a.get("name") == "DEMO-ART"), None)
    if not demo_art:
        demo_art = post("sales", "/api/artworks", {"customerId": demo_cust["id"], "name": "DEMO-ART"})
    vers = get("sales", f"/api/artwork-versions?artworkId={demo_art['id']}&size=20").get("content", [])
    demo_ver = next((v for v in vers if v.get("artworkId") == demo_art["id"]), None)
    if not demo_ver:
        demo_ver = post("sales", "/api/artwork-versions", {"artworkId": demo_art["id"], "versionNumber": 1, "fileUrl": "https://files.example.test/demo-logo.png"})
        post("sales", f"/api/artwork-versions/{demo_ver['id']}/approve", {"comment": "Demo approved"})
    elif demo_ver.get("status") != "APPROVED":
        post("sales", f"/api/artwork-versions/{demo_ver['id']}/approve", {"comment": "Demo approved"})

    orders = get("sales", "/api/orders?size=100").get("content", [])
    demo_notes = {o.get("notes") for o in orders if (o.get("notes") or "").startswith("[DEMO]")}
    var_id = variants[0]["id"]

    # Order A: DELIVERED + PASSED quality inspection
    if "[DEMO] Commande livree" not in demo_notes:
        o1 = post("sales", "/api/orders", {
            "customerId": demo_cust["id"],
            "notes": "[DEMO] Commande livree",
            "items": [{"productVariantId": var_id, "quantity": 60, "artworkVersionId": demo_ver["id"]}],
        })
        oid = o1["order"]["id"]
        post("sales", f"/api/orders/{oid}/confirm", None)
        po_id = get("sales", f"/api/orders/{oid}")["order"]["productionOrderId"]
        if tshirt_mat:
            req("prodmanager", "PUT", f"/api/production-orders/{po_id}/requirements", {"items": [{"materialId": tshirt_mat["id"], "quantity": 10}]})
            post("prodmanager", f"/api/production-orders/{po_id}/release", None)
        started = post("prodmanager", f"/api/production-orders/{po_id}/start", None)
        for op in started.get("operations", []):
            req("prodmanager", "PUT", f"/api/production-operations/{op['id']}/assignment", {"assignedTo": "operator1"})
            post("operator1", f"/api/production-operations/{op['id']}/start", None)
            post("operator1", f"/api/production-operations/{op['id']}/complete", {"completedQuantity": 60, "goodQuantity": 59, "rejectedQuantity": 1})
        post("quality", "/api/quality-inspections", {
            "productionOrderId": po_id, "orderId": oid, "inspectedQuantity": 60, "defectQuantity": 1,
            "result": "PASSED", "defects": [{"defectType": "Micro-tache", "quantity": 1}],
        })
        post("sales", f"/api/orders/{oid}/transition", {"toStatus": "SHIPPED"})
        post("sales", f"/api/orders/{oid}/transition", {"toStatus": "DELIVERED"})
        print("  created [DEMO] Commande livree + OF + inspection PASSED")

    # Order B: IN_PRODUCTION (active OF)
    if "[DEMO] Commande en production" not in demo_notes:
        o2 = post("sales", "/api/orders", {
            "customerId": demo_cust["id"],
            "notes": "[DEMO] Commande en production",
            "items": [{"productVariantId": var_id, "quantity": 40, "artworkVersionId": demo_ver["id"]}],
        })
        oid2 = o2["order"]["id"]
        post("sales", f"/api/orders/{oid2}/confirm", None)
        po_id2 = get("sales", f"/api/orders/{oid2}")["order"]["productionOrderId"]
        if tshirt_mat:
            req("prodmanager", "PUT", f"/api/production-orders/{po_id2}/requirements", {"items": [{"materialId": tshirt_mat["id"], "quantity": 10}]})
            post("prodmanager", f"/api/production-orders/{po_id2}/release", None)
        post("prodmanager", f"/api/production-orders/{po_id2}/start", None)
        print("  created [DEMO] Commande en production + OF IN_PROGRESS")

    # Order C: DRAFT
    if "[DEMO] Commande brouillon" not in demo_notes:
        post("sales", "/api/orders", {
            "customerId": demo_cust["id"],
            "notes": "[DEMO] Commande brouillon",
            "items": [{"productVariantId": var_id, "quantity": 20, "artworkVersionId": demo_ver["id"]}],
        })
        print("  created [DEMO] Commande brouillon")

# 6. Keep machine telemetry fresh so /wall shows live RUNNING machines
machines = get("maintenance", "/api/machines?size=50").get("content", [])
now = datetime.datetime.now(datetime.timezone.utc)
for idx, m in enumerate(m for m in machines if m.get("code") in {"M-DTF-01", "M-DTF-02", "M-DRY-01", "M-PRESS-01"}):
    fresh = False
    try:
        lat = get("maintenance", f"/api/machines/{m['id']}/telemetry/latest")
        if lat and lat.get("recordedAt"):
            dt = datetime.datetime.fromisoformat(lat["recordedAt"].replace("Z", "+00:00"))
            fresh = (now - dt).total_seconds() < 90
    except Exception:
        fresh = False
    if not fresh:
        base_t = 165.0 if m["type"] in ("DRYER", "PRESS") else 34.0
        for k in range(6):
            ts = (now - datetime.timedelta(seconds=(5 - k) * 10)).strftime("%Y-%m-%dT%H:%M:%S.000Z")
            post("maintenance", "/api/telemetry", {
                "machineId": m["id"], "status": "RUNNING",
                "temperature": round(base_t + math.sin(k + idx) * 1.5, 1),
                "counter": 120 + idx * 40 + k * 3, "speed": 1.2, "cycleTimeSeconds": 32, "recordedAt": ts,
            })

print("Seed done.")
