#!/usr/bin/env python3
"""Seeds reference data (machines, workstations, materials, catalog, a customer) through the Gateway. Idempotent-ish: ignores 409."""
import json, os, sys, urllib.error, urllib.parse, urllib.request
KC = os.getenv("KEYCLOAK_URL", "http://localhost:9080"); GW = os.getenv("GATEWAY_URL", "http://localhost:8080")
PWD = os.getenv("DEMO_PASSWORD") or sys.exit("DEMO_PASSWORD is required")
T = {}
def tok(u):
    if u not in T:
        d = urllib.parse.urlencode({"grant_type": "password", "client_id": "printflow-cli", "username": u, "password": PWD}).encode()
        T[u] = json.load(urllib.request.urlopen(urllib.request.Request(f"{KC}/realms/PRINTFLOW/protocol/openid-connect/token", data=d)))["access_token"]
    return T[u]
def post(u, path, body):
    r = urllib.request.Request(GW + path, method="POST", data=json.dumps(body).encode(), headers={"Content-Type": "application/json", "Authorization": "Bearer " + tok(u)})
    try:
        return json.load(urllib.request.urlopen(r))
    except urllib.error.HTTPError as e:
        if e.code == 409: print("  exists:", path, body.get("code") or body.get("sku") or body.get("reference") or body.get("customerCode")); return None
        raise
for code, name, typ in [("M-DTF-01", "Imprimante DTF 1", "DTF"), ("M-DTF-02", "Imprimante DTF 2", "DTF"), ("M-DRY-01", "Four de sechage", "DRYER"), ("M-PRESS-01", "Presse a chaud", "PRESS")]:
    post("maintenance", "/api/machines", {"code": code, "name": name, "type": typ})
for code, name, m in [("WS-PREP", "Poste preparation", None), ("WS-DTF-1", "Poste impression DTF 1", "M-DTF-01"), ("WS-DRY", "Poste sechage", "M-DRY-01"), ("WS-QC", "Poste controle", None), ("WS-PACK", "Poste emballage", None)]:
    post("prodmanager", "/api/workstations", {"code": code, "name": name, "machineCode": m})
mats = [("TSHIRT-WHT-M", "T-shirt blanc M", "BLANK_GARMENT", "pcs", 50, 800), ("TSHIRT-BLK-L", "T-shirt noir L", "BLANK_GARMENT", "pcs", 50, 600),
        ("INK-CMYK-1L", "Encre DTF CMYK 1L", "INK", "L", 5, 40), ("FILM-DTF-ROLL", "Film DTF rouleau", "FILM", "roll", 3, 20),
        ("POWDER-1KG", "Poudre adhesive 1kg", "POWDER", "kg", 5, 30), ("BAG-PACK", "Sachet emballage", "PACKAGING", "pcs", 100, 2000)]
for sku, name, cat, unit, mn, qty in mats:
    m = post("warehouse", "/api/materials", {"sku": sku, "name": name, "category": cat, "unit": unit, "minThreshold": mn})
    if m: post("warehouse", "/api/stock-movements", {"materialId": m["id"], "type": "RECEIPT", "quantity": qty, "reason": "Opening stock"})
CATALOG = [("TS-180", "T-shirt coton 180g", "TSHIRT", 45, ("S", "M", "L", "XL"), ("Blanc", "Noir", "Bleu", "Rouge", "Gris")),
           ("HD-320", "Hoodie 320g", "HOODIE", 120, ("S", "M", "L", "XL"), ("Blanc", "Noir", "Marine", "Gris")),
           ("PL-220", "Polo piquet 220g", "POLO", 70, ("S", "M", "L", "XL"), ("Blanc", "Noir", "Marine", "Rouge")),
           ("WW-240", "Veste de travail 240g", "WORKWEAR", 150, ("M", "L", "XL"), ("Marine", "Noir", "Orange")),
           ("CP-100", "Casquette coton", "CAP", 30, ("Unique",), ("Noir", "Blanc", "Marine", "Rouge", "Beige")),
           ("TB-140", "Tote bag coton 140g", "TOTE", 25, ("Unique",), ("Beige", "Noir", "Blanc")),
           ("FB-150", "Tissu coton imprime au metre", "FABRIC", 60, ("1m", "5m", "10m"), ("Blanc", "Beige"))]
for ref, name, cat, price, sizes, colors in CATALOG:
    p = post("sales", "/api/products", {"reference": ref, "name": name, "category": cat, "basePrice": price})
    if p:
        for size in sizes:
            for color in colors:
                post("sales", "/api/product-variants", {"productId": p["id"], "sku": f"{ref}-{size}-{color[:3].upper()}", "size": size, "color": color, "extraPrice": 3 if size == "XL" else 0})
post("sales", "/api/customers", {"customerCode": "C-DEMO", "type": "BUSINESS", "displayName": "Demo Textile SARL", "email": "customer@printflow.test", "ice": "001234567000089"})
print("Seed done.")
