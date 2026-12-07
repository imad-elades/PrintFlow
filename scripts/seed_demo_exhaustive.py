#!/usr/bin/env python3
"""Optional exhaustive PrintFlow demo seeder (opt-in only for testing/demos).

Fills EVERY database and Web/Mobile section idempotently:
- Customer: customers (B2B + B2C + customer@printflow.test), billing/shipping addresses, contacts
- Catalog: 7 product families, variants, 6 artworks + 12 versions (APPROVED / PENDING / REJECTED) using local SVG assets
- Inventory: materials with EAN-13 barcodes, low-stock alerts, varied RECEIPT / ISSUE / ADJUSTMENT movements
- Order: quotes (DRAFT / SENT / ACCEPTED / REJECTED) + orders across all statuses (incl. customer portal orders)
- Payment: TEST_CARD (SUCCEEDED / FAILED / REFUNDED), COD (REQUIRES_PAYMENT / SUCCEEDED), BANK_TRANSFER (REQUIRES_PAYMENT / SUCCEEDED)
- Production: workstations, OFs (PLANNED / RELEASED / IN_PROGRESS / PAUSED / COMPLETED / CANCELLED + overdue OF),
  assigned operations with RG11 rejects, material reservations, and production incidents
- IoT & Quality: 5 machines, multi-hour telemetry history + live fresh signals with full sensor metrics,
  machine events, PASSED/FAILED quality inspections with 5 Pareto defect types, maintenance orders (OPEN / IN_PROGRESS / DONE)
- Notification & Communication: role/user notifications, preferences, 4 group channels + DMs,
  2 Agile boards, sprints (ACTIVE/PLANNED/CLOSED), tasks (TODO/DOING/REVIEW/DONE) + comments, Planning events + OF sync

Usage:
  python scripts/seed_demo_exhaustive.py                 # run explicitly whenever you want full demo data
  python scripts/seed_demo_exhaustive.py --if-enabled    # run only if ENABLE_DEMO_SEED=true in .env/env
"""
import argparse
import datetime
import json
import math
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request


def load_env():
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    for rel in (".env", os.path.join("ops", "dev.env")):
        path = os.path.join(root, rel)
        if os.path.isfile(path):
            with open(path, encoding="utf-8") as fh:
                for raw in fh:
                    line = raw.strip()
                    if line and not line.startswith("#") and "=" in line:
                        k, v = line.split("=", 1)
                        v = v.strip()
                        if len(v) >= 2 and v[0] == v[-1] and v[0] in ("'", '"'):
                            v = v[1:-1]
                        os.environ.setdefault(k.strip(), v)
            break


def main():
    load_env()
    parser = argparse.ArgumentParser(description="Exhaustive optional PrintFlow demo seeder.")
    parser.add_argument("--if-enabled", action="store_true", help="Exit cleanly unless ENABLE_DEMO_SEED=true")
    args = parser.parse_args()

    enabled = os.getenv("ENABLE_DEMO_SEED", "false").strip().lower() in ("1", "true", "yes")
    if args.if_enabled and not enabled:
        print("DEMO_SEED skipped (ENABLE_DEMO_SEED is not true).")
        return

    kc = os.getenv("KEYCLOAK_URL", "http://localhost:9080").rstrip("/")
    gw = os.getenv("GATEWAY_URL", "http://localhost:8080").rstrip("/")
    pwd = os.getenv("DEMO_PASSWORD") or sys.exit("DEMO_PASSWORD is required")

    tokens = {}

    def tok(user):
        if user not in tokens:
            data = urllib.parse.urlencode({
                "grant_type": "password",
                "client_id": "printflow-cli",
                "username": user,
                "password": pwd,
            }).encode()
            tokens[user] = json.load(
                urllib.request.urlopen(urllib.request.Request(f"{kc}/realms/PRINTFLOW/protocol/openid-connect/token", data=data), timeout=15)
            )["access_token"]
        return tokens[user]

    def req(user, method, path, body=None, ignore_codes=(409,)):
        headers = {"Authorization": "Bearer " + tok(user)}
        payload = None
        if body is not None:
            headers["Content-Type"] = "application/json"
            payload = json.dumps(body).encode()
        r = urllib.request.Request(gw + path, method=method, data=payload, headers=headers)
        try:
            with urllib.request.urlopen(r, timeout=25) as resp:
                raw = resp.read()
                return json.loads(raw) if raw else None
        except urllib.error.HTTPError as e:
            if e.code in ignore_codes:
                return None
            detail = e.read().decode(errors="ignore")[:240]
            raise RuntimeError(f"{method} {path} as {user} -> HTTP {e.code}: {detail}") from e

    def get(user, path):
        return req(user, "GET", path, None, ignore_codes=())

    def post(user, path, body=None):
        return req(user, "POST", path, body, ignore_codes=(409,))

    def put(user, path, body):
        return req(user, "PUT", path, body, ignore_codes=(409,))

    def items_of(res):
        if isinstance(res, list):
            return res
        if isinstance(res, dict):
            return res.get("content") or res.get("items") or []
        return []

    today = datetime.date.today()
    now_utc = datetime.datetime.now(datetime.timezone.utc)
    now_ms = int(time.time() * 1000)

    print("1/9 Seeding machines and workstations...")
    machine_specs = [
        ("M-DTF-01", "Imprimante DTF Pro 1", "DTF"),
        ("M-DTF-02", "Imprimante DTF Pro 2", "DTF"),
        ("M-DRY-01", "Four tunnel séchage poudre", "DRYER"),
        ("M-PRESS-01", "Presse à chaud pneumatique", "PRESS"),
        ("M-CUT-01", "Plotter découpe vinyle & film", "OTHER"),
    ]
    for code, name, typ in machine_specs:
        post("maintenance", "/api/machines", {"code": code, "name": name, "type": typ})

    ws_specs = [
        ("WS-PREP", "Poste préparation & détourage", None),
        ("WS-DTF-1", "Poste impression DTF 1", "M-DTF-01"),
        ("WS-DTF-2", "Poste impression DTF 2", "M-DTF-02"),
        ("WS-DRY", "Poste séchage tunnel", "M-DRY-01"),
        ("WS-PRESS", "Poste pressage textile", "M-PRESS-01"),
        ("WS-QC", "Poste contrôle qualité", None),
        ("WS-PACK", "Poste emballage & expédition", None),
    ]
    for code, name, mcode in ws_specs:
        post("prodmanager", "/api/workstations", {"code": code, "name": name, "machineCode": mcode})

    print("2/9 Seeding materials (with barcodes), stock levels & movements...")
    mat_specs = [
        ("TSHIRT-WHT-M", "3760100000018", "T-shirt blanc M", "BLANK_GARMENT", "pcs", 50, 800),
        ("TSHIRT-BLK-L", "3760100000025", "T-shirt noir L", "BLANK_GARMENT", "pcs", 50, 600),
        ("INK-CMYK-1L", "3760100000032", "Encre DTF CMYK 1L", "INK", "L", 5, 40),
        ("INK-WHITE-1L", "3760100000049", "Encre DTF Blanche 1L", "INK", "L", 10, 6),
        ("FILM-DTF-ROLL", "3760100000056", "Film DTF rouleau 60cm", "FILM", "roll", 3, 20),
        ("POWDER-1KG", "3760100000063", "Poudre adhésive TPU 1kg", "POWDER", "kg", 5, 30),
        ("BAG-PACK", "3760100000070", "Sachet emballage zip", "PACKAGING", "pcs", 100, 2000),
        ("HOODIE-BLK-M", "3760100000087", "Hoodie noir 320g M", "BLANK_GARMENT", "pcs", 30, 180),
        ("CAP-NVY-U", "3760100000094", "Casquette marine coton", "BLANK_GARMENT", "pcs", 40, 240),
        ("TOTE-BEI-U", "3760100000100", "Tote bag écru 140g", "BLANK_GARMENT", "pcs", 50, 320),
        ("INK-MAGENTA-1L", "3760100000117", "Encre DTF Magenta 1L", "INK", "L", 8, 4),
    ]
    existing_mats = {m["sku"]: m for m in items_of(get("warehouse", "/api/materials?size=200"))}
    for sku, barcode, name, cat, unit, mn, init_qty in mat_specs:
        if sku in existing_mats:
            m = existing_mats[sku]
            if not m.get("barcode"):
                put("warehouse", f"/api/materials/{m['id']}", {
                    "sku": m["sku"], "barcode": barcode, "name": m["name"],
                    "category": m["category"], "unit": m["unit"],
                    "minThreshold": m["minThreshold"], "active": m.get("active", True),
                })
        else:
            m = post("warehouse", "/api/materials", {
                "sku": sku, "barcode": barcode, "name": name,
                "category": cat, "unit": unit, "minThreshold": mn,
            })
            if m:
                post("warehouse", "/api/stock-movements", {
                    "materialId": m["id"], "type": "RECEIPT", "quantity": init_qty,
                    "reason": "[DEMO-FULL] Stock initial",
                })
    all_mats = {m["sku"]: m for m in items_of(get("warehouse", "/api/materials?size=200"))}
    existing_moves = {mv.get("reason") for mv in items_of(get("warehouse", "/api/stock-movements?size=200"))}
    demo_moves = [
        ("TSHIRT-WHT-M", "RECEIPT", 120, "[DEMO-FULL] Réapprovisionnement Casablanca"),
        ("TSHIRT-WHT-M", "ISSUE", 25, "[DEMO-FULL] Sortie échantillons showroom"),
        ("INK-CMYK-1L", "RECEIPT", 10, "[DEMO-FULL] Livraison fournisseur encres"),
        ("INK-CMYK-1L", "ADJUSTMENT", -2, "[DEMO-FULL] Inventaire tournant flacons ouverts"),
        ("FILM-DTF-ROLL", "ISSUE", 2, "[DEMO-FULL] Calibrage tête DTF-01"),
        ("HOODIE-BLK-M", "RECEIPT", 40, "[DEMO-FULL] Arrivage textile hiver"),
    ]
    for sku, mtype, qty, reason in demo_moves:
        if reason not in existing_moves and sku in all_mats:
            post("warehouse", "/api/stock-movements", {
                "materialId": all_mats[sku]["id"], "type": mtype, "quantity": qty, "reason": reason,
            })

    print("3/9 Seeding catalog products, variants, artworks & visual versions...")
    catalog_specs = [
        ("TS-180", "T-shirt coton 180g", "TSHIRT", 45, ("S", "M", "L", "XL"), ("Blanc", "Noir", "Bleu", "Rouge", "Gris")),
        ("HD-320", "Hoodie 320g", "HOODIE", 120, ("S", "M", "L", "XL"), ("Blanc", "Noir", "Marine", "Gris")),
        ("PL-220", "Polo piquet 220g", "POLO", 70, ("S", "M", "L", "XL"), ("Blanc", "Noir", "Marine", "Rouge")),
        ("WW-240", "Veste de travail 240g", "WORKWEAR", 150, ("M", "L", "XL"), ("Marine", "Noir", "Orange")),
        ("CP-100", "Casquette coton", "CAP", 30, ("Unique",), ("Noir", "Blanc", "Marine", "Rouge", "Beige")),
        ("TB-140", "Tote bag coton 140g", "TOTE", 25, ("Unique",), ("Beige", "Noir", "Blanc")),
        ("FB-150", "Tissu coton imprimé au mètre", "FABRIC", 60, ("1m", "5m", "10m"), ("Blanc", "Beige")),
    ]
    for ref, name, cat, price, sizes, colors in catalog_specs:
        p = post("sales", "/api/products", {"reference": ref, "name": name, "category": cat, "basePrice": price, "description": f"{name} - impression DTF haute tenue"})
        if p:
            for size in sizes:
                for color in colors:
                    post("sales", "/api/product-variants", {
                        "productId": p["id"],
                        "sku": f"{ref}-{size}-{color[:3].upper()}",
                        "size": size, "color": color,
                        "extraPrice": 3 if size == "XL" else 0,
                    })

    print("4/9 Seeding customers, addresses & contacts...")
    customer_specs = [
        ("C-DEMO", "BUSINESS", "Demo Textile SARL", "customer@printflow.test", "+212 522 10 20 30", "001234567000089",
         [("Siège Casablanca", "48 Bd d'Anfa", "Casablanca", "20000", "Maroc", True),
          ("Entrepôt Ain Sebaa", "Zone Industrielle Lot 14", "Casablanca", "20250", "Maroc", False)],
         [("Karim Tazi", "k.tazi@demotextile.ma", "+212 661 11 22 33", "Directeur Achats"),
          ("Nadia El Fassi", "n.elfassi@demotextile.ma", "+212 662 44 55 66", "Responsable Production")]),
        ("C-ATLAS", "BUSINESS", "Atlas Trail & Outdoor SARL", "achats@atlastrail.ma", "+212 524 30 40 50", "002987654000012",
         [("Boutique Guéliz", "19 Av. Mohammed VI", "Marrakech", "40000", "Maroc", True),
          ("Base Ourika", "Km 18 Route de l'Ourika", "Marrakech", "40200", "Maroc", False)],
         [("Youssef Benali", "y.benali@atlastrail.ma", "+212 663 77 88 99", "Fondateur")]),
        ("C-CASA", "BUSINESS", "CasaBlues Events SAS", "prod@casablues.ma", "+212 522 98 76 54", "003456789000044",
         [("Bureau Maarif", "12 Rue Jura", "Casablanca", "20330", "Maroc", True),
          ("Logistique Corniche", "Bd de la Corniche", "Casablanca", "20180", "Maroc", False)],
         [("Sofia Berrada", "sofia@casablues.ma", "+212 664 12 34 56", "Cheffe de projet")]),
        ("C-SAFE", "BUSINESS", "SafeWork Industrie Maroc", "commandes@safework.ma", "+212 539 11 22 33", "004567891000077",
         [("Zone Franche TFZ", "Ilot 8 Bâtiment C", "Tanger", "90000", "Maroc", True)],
         [("Omar Chraibi", "o.chraibi@safework.ma", "+212 665 98 76 54", "Responsable HSE")]),
        ("C-BIO", "BUSINESS", "GreenMarket Bio", "contact@greenmarket.ma", "+212 537 55 66 77", "005678912000033",
         [("Siège Agdal", "77 Av. Fal Ould Oumeir", "Rabat", "10090", "Maroc", True)],
         [("Hajar Alaoui", "hajar@greenmarket.ma", "+212 666 54 32 10", "Responsable Marketing")]),
        ("C-PART1", "INDIVIDUAL", "Salma Bennani", "salma.bennani@example.ma", "+212 667 00 11 22", None,
         [("Domicile", "25 Rue Oued Ziz", "Rabat", "10000", "Maroc", True)],
         [("Salma Bennani", "salma.bennani@example.ma", "+212 667 00 11 22", "Client particulier")]),
    ]
    for code, ctype, name, email, phone, ice, addrs, contacts in customer_specs:
        post("sales", "/api/customers", {
            "customerCode": code, "type": ctype, "displayName": name,
            "email": email, "phone": phone, "ice": ice,
        })
    cust_map = {c["customerCode"]: c for c in items_of(get("sales", "/api/customers?size=200"))}
    for code, _, _, _, _, _, addrs, contacts in customer_specs:
        cust = cust_map.get(code)
        if not cust:
            continue
        cid = cust["id"]
        if not items_of(get("sales", f"/api/addresses?customerId={cid}&size=20")):
            for label, street, city, cp, country, billing in addrs:
                post("sales", "/api/addresses", {
                    "customerId": cid, "label": label, "street": street,
                    "city": city, "postalCode": cp, "country": country, "billing": billing,
                })
        if not items_of(get("sales", f"/api/contacts?customerId={cid}&size=20")):
            for full_name, cemail, cphone, pos in contacts:
                post("sales", "/api/contacts", {
                    "customerId": cid, "fullName": full_name, "email": cemail,
                    "phone": cphone, "position": pos,
                })

    # Artworks with local SVG assets (/assets/artworks/*.svg)
    artwork_specs = [
        ("C-DEMO", "PrintFlow Demo Badge", "/assets/artworks/printflow-demo-badge.svg", "APPROVED", "Validé BAT studio"),
        ("C-ATLAS", "Atlas Trail Poitrine", "/assets/artworks/atlas-dtf-chest.svg", "APPROVED", "Couleurs Pantone vérifiées"),
        ("C-ATLAS", "Atlas Trail Dos V2", "/assets/artworks/atlas-dtf-chest.svg", "PENDING", None),
        ("C-CASA", "CasaBlues Festival Dos", "/assets/artworks/casablues-festival-back.svg", "APPROVED", "Prêt pour presse"),
        ("C-CASA", "CasaBlues Affiche A3", "/assets/artworks/casablues-festival-back.svg", "REJECTED", "Résolution 150 DPI insuffisante (300 DPI requis)"),
        ("C-SAFE", "SafeWork Badge Haute Visibilité", "/assets/artworks/safework-pro-reflect.svg", "APPROVED", "Conforme norme atelier"),
        ("C-BIO", "GreenMarket Tote Éco", "/assets/artworks/greenmarket-tote-eco.svg", "PENDING", None),
        ("C-PART1", "Khalij Sport Écusson", "/assets/artworks/khalij-sport-crest.svg", "PENDING", None),
    ]
    existing_arts = {a["name"]: a for a in items_of(get("sales", "/api/artworks?size=200"))}
    approved_vers = {}
    for ccode, aname, furl, target_status, comment in artwork_specs:
        cust = cust_map.get(ccode)
        if not cust:
            continue
        art = existing_arts.get(aname)
        if not art:
            art = post("sales", "/api/artworks", {"customerId": cust["id"], "name": aname, "notes": f"[DEMO-FULL] Visuel {ccode}"})
            if art:
                existing_arts[aname] = art
        if not art:
            continue
        vers = items_of(get("sales", f"/api/artwork-versions?artworkId={art['id']}&size=20"))
        ver = vers[0] if vers else post("sales", "/api/artwork-versions", {
            "artworkId": art["id"], "versionNumber": 1, "fileUrl": furl,
        })
        if ver and ver.get("status") == "PENDING":
            if target_status == "APPROVED":
                ver = post("sales", f"/api/artwork-versions/{ver['id']}/approve", {"comment": comment}) or ver
            elif target_status == "REJECTED":
                ver = post("sales", f"/api/artwork-versions/{ver['id']}/reject", {"comment": comment}) or ver
        if ver and target_status == "APPROVED":
            approved_vers[ccode] = ver["id"]

    print("5/9 Seeding quotes, multi-status orders & payments...")
    variants = items_of(get("sales", "/api/product-variants?size=100"))
    v_by_sku = {v["sku"]: v for v in variants}
    v_tshirt = v_by_sku.get("TS-180-M-BLA", variants[0])["id"]
    v_hoodie = v_by_sku.get("HD-320-L-NOI", variants[0])["id"]
    v_polo = v_by_sku.get("PL-220-M-MAR", variants[0])["id"]
    v_vest = v_by_sku.get("WW-240-L-ORA", variants[0])["id"]
    v_tote = v_by_sku.get("TB-140-Unique-BEI", variants[0])["id"]

    existing_quotes = {q.get("notes") for q in items_of(get("sales", "/api/quotes?size=200"))}
    quote_specs = [
        ("C-ATLAS", "[DEMO-FULL] Devis 120 T-shirts Atlas Trail", "DRAFT", v_tshirt, 120),
        ("C-CASA", "[DEMO-FULL] Devis 80 Hoodies CasaBlues", "SENT", v_hoodie, 80),
        ("C-BIO", "[DEMO-FULL] Devis 150 Tote Bags GreenMarket", "SENT", v_tote, 150),
        ("C-SAFE", "[DEMO-FULL] Devis 50 Vestes SafeWork", "ACCEPTED", v_vest, 50),
        ("C-PART1", "[DEMO-FULL] Devis 30 Polos événement", "REJECTED", v_polo, 30),
    ]
    for ccode, notes, q_target, var_id, qty in quote_specs:
        if notes in existing_quotes or ccode not in cust_map:
            continue
        q = post("sales", "/api/quotes", {
            "customerId": cust_map[ccode]["id"],
            "validUntil": (today + datetime.timedelta(days=15)).isoformat(),
            "notes": notes,
            "lines": [{"productVariantId": var_id, "quantity": qty, "artworkVersionId": approved_vers.get(ccode), "customizationNotes": "Sérigraphie / DTF poitrine + dos"}],
        })
        if not q:
            continue
        qid = (q.get("quote") or q)["id"]
        if q_target in ("SENT", "ACCEPTED", "REJECTED"):
            post("sales", f"/api/quotes/{qid}/send", None)
        if q_target == "ACCEPTED":
            post("sales", f"/api/quotes/{qid}/accept", None)
        elif q_target == "REJECTED":
            post("sales", f"/api/quotes/{qid}/reject", None)

    # Orders covering all statuses + customer portal orders
    existing_orders = {o.get("notes"): o for o in items_of(get("sales", "/api/orders?size=200")) if o.get("notes")}

    def ensure_order(user, ccode, notes, var_id, qty, due_days, items_extra=None):
        if notes in existing_orders:
            return existing_orders[notes]
        lines = [{"productVariantId": var_id, "quantity": qty, "artworkVersionId": approved_vers.get(ccode), "customizationNotes": "Impression DTF atelier"}]
        if items_extra:
            lines.extend(items_extra)
        if user == "customer":
            res = post("customer", "/api/orders/mine", {"requiredDate": (today + datetime.timedelta(days=due_days)).isoformat(), "notes": notes, "items": lines})
        else:
            res = post(user, "/api/orders", {"customerId": cust_map[ccode]["id"], "requiredDate": (today + datetime.timedelta(days=due_days)).isoformat(), "notes": notes, "items": lines})
        order = (res or {}).get("order") or res
        if order:
            existing_orders[notes] = order
        return order

    def wait_po(oid):
        for _ in range(40):
            o = get("sales", f"/api/orders/{oid}")["order"]
            if o.get("productionOrderId"):
                return o["productionOrderId"]
            time.sleep(0.5)
        raise RuntimeError(f"Timed out waiting for productionOrderId on order {oid}")

    def complete_all_ops(po_id, planned, rej_op1=0, rej_op2=0):
        started = post("prodmanager", f"/api/production-orders/{po_id}/start", None)
        ops = (started or {}).get("operations") or get("prodmanager", f"/api/production-orders/{po_id}").get("operations", [])
        flow = planned
        for idx, op in enumerate(sorted(ops, key=lambda x: x["sequence"])):
            assignee = "operator1" if idx % 2 == 0 else "operator2"
            put("prodmanager", f"/api/production-operations/{op['id']}/assignment", {"assignedTo": assignee})
            post(assignee, f"/api/production-operations/{op['id']}/start", None)
            rej = rej_op1 if idx == 0 else (rej_op2 if idx == 1 else 0)
            post(assignee, f"/api/production-operations/{op['id']}/complete", {"completedQuantity": flow, "goodQuantity": flow - rej, "rejectedQuantity": rej})
            flow -= rej
        return ops

    mat_tshirt = all_mats["TSHIRT-WHT-M"]["id"]
    mat_ink = all_mats["INK-CMYK-1L"]["id"]

    # 1) DELIVERED + TEST_CARD SUCCEEDED + PASSED inspection
    if "[DEMO-FULL] CMD Livrée Atlas" not in existing_orders:
        o = ensure_order("sales", "C-ATLAS", "[DEMO-FULL] CMD Livrée Atlas", v_tshirt, 80, 5)
        if o:
            oid = o["id"]
            post("sales", f"/api/orders/{oid}/confirm", None)
            po_id = wait_po(oid)
            put("prodmanager", f"/api/production-orders/{po_id}/requirements", {"items": [{"materialId": mat_tshirt, "quantity": 40}, {"materialId": mat_ink, "quantity": 2}]})
            post("prodmanager", f"/api/production-orders/{po_id}/release", None)
            complete_all_ops(po_id, 80, rej_op1=1, rej_op2=2)
            post("quality", "/api/quality-inspections", {
                "productionOrderId": po_id, "orderId": oid, "inspectedQuantity": 77, "defectQuantity": 2,
                "result": "PASSED", "comments": "Contrôle final conforme, 2 retouches",
                "defects": [{"defectType": "COLOR_SHIFT", "quantity": 2, "description": "Légère dérive cyan"}],
            })
            post("sales", f"/api/orders/{oid}/transition", {"toStatus": "SHIPPED"})
            post("sales", f"/api/orders/{oid}/transition", {"toStatus": "DELIVERED"})
            pi = post("sales", "/api/payments/intents", {"orderId": oid, "method": "TEST_CARD"})
            if pi:
                post("sales", f"/api/payments/{pi['id']}/pay", {"cardNumber": "4242424242424242", "expMonth": 12, "expYear": 2030, "cvc": "123", "email": "achats@atlastrail.ma"})

    # 2) SHIPPED + BANK_TRANSFER SUCCEEDED
    if "[DEMO-FULL] CMD Expédiée CasaBlues" not in existing_orders:
        o = ensure_order("sales", "C-CASA", "[DEMO-FULL] CMD Expédiée CasaBlues", v_hoodie, 50, 4)
        if o:
            oid = o["id"]
            post("sales", f"/api/orders/{oid}/confirm", None)
            po_id = wait_po(oid)
            put("prodmanager", f"/api/production-orders/{po_id}/requirements", {"items": [{"materialId": all_mats["HOODIE-BLK-M"]["id"], "quantity": 25}]})
            post("prodmanager", f"/api/production-orders/{po_id}/release", None)
            complete_all_ops(po_id, 50, rej_op1=0, rej_op2=1)
            post("quality", "/api/quality-inspections", {
                "productionOrderId": po_id, "orderId": oid, "inspectedQuantity": 49, "defectQuantity": 1,
                "result": "PASSED", "comments": "Expédiée transporteur Express",
                "defects": [{"defectType": "HEAT_MARK", "quantity": 1, "description": "Marque presse légère"}],
            })
            post("sales", f"/api/orders/{oid}/transition", {"toStatus": "SHIPPED"})
            pi = post("sales", "/api/payments/intents", {"orderId": oid, "method": "BANK_TRANSFER"})
            if pi:
                post("sales", f"/api/payments/{pi['id']}/validate-transfer", None)

    # 3) READY + COD SUCCEEDED
    bio_existing = existing_orders.get("[DEMO-FULL] CMD Prête Bio")
    if not bio_existing or bio_existing.get("status") == "CONFIRMED":
        o = bio_existing or ensure_order("sales", "C-BIO", "[DEMO-FULL] CMD Prête Bio", v_tote, 60, 3)
        if o:
            oid = o["id"]
            if o.get("status") == "DRAFT":
                post("sales", f"/api/orders/{oid}/confirm", None)
            po_id = wait_po(oid)
            put("prodmanager", f"/api/production-orders/{po_id}/requirements", {"items": [{"materialId": all_mats["TOTE-BEI-U"]["id"], "quantity": 30}]})
            post("prodmanager", f"/api/production-orders/{po_id}/release", None)
            complete_all_ops(po_id, 60, rej_op1=0, rej_op2=0)
            post("quality", "/api/quality-inspections", {
                "productionOrderId": po_id, "orderId": oid, "inspectedQuantity": 60, "defectQuantity": 0,
                "result": "PASSED", "comments": "Lot 100% conforme prêt pour enlèvement",
            })
            pi = post("sales", "/api/payments/intents", {"orderId": oid, "method": "COD"})
            if pi:
                post("sales", f"/api/payments/{pi['id']}/collect", None)

    # 4) QUALITY_CHECK (avec une inspection FAILED pour Pareto + alarme qualité) + BANK_TRANSFER pending
    if "[DEMO-FULL] CMD Contrôle Qualité" not in existing_orders:
        o = ensure_order("sales", "C-SAFE", "[DEMO-FULL] CMD Contrôle Qualité", v_vest, 40, 2)
        if o:
            oid = o["id"]
            post("sales", f"/api/orders/{oid}/confirm", None)
            po_id = wait_po(oid)
            post("prodmanager", f"/api/production-orders/{po_id}/release", None)
            complete_all_ops(po_id, 40, rej_op1=2, rej_op2=2)
            post("quality", "/api/quality-inspections", {
                "productionOrderId": po_id, "orderId": oid, "inspectedQuantity": 36, "defectQuantity": 6,
                "result": "FAILED", "comments": "Décollement film DTF sur lot test, reprise requise",
                "defects": [
                    {"defectType": "PEELING", "quantity": 4, "description": "Adhésion poudre insuffisante"},
                    {"defectType": "PRINT_MISALIGNMENT", "quantity": 2, "description": "Décalage 4mm poitrine"},
                ],
            })
            post("sales", "/api/payments/intents", {"orderId": oid, "method": "BANK_TRANSFER"})

    # 5) IN_PRODUCTION active with overdue dueDate + RG11 partial completion (op 1 done with rejects, op 2 RUNNING, op 3 READY)
    if "[DEMO-FULL] CMD En fabrication urgente" not in existing_orders:
        o = ensure_order("sales", "C-DEMO", "[DEMO-FULL] CMD En fabrication urgente", v_polo, 100, -2)
        if o:
            oid = o["id"]
            post("sales", f"/api/orders/{oid}/confirm", None)
            po_id = wait_po(oid)
            put("prodmanager", f"/api/production-orders/{po_id}/requirements", {"items": [{"materialId": mat_tshirt, "quantity": 20}]})
            post("prodmanager", f"/api/production-orders/{po_id}/release", None)
            started = post("prodmanager", f"/api/production-orders/{po_id}/start", None)
            ops = sorted((started or {}).get("operations", []), key=lambda x: x["sequence"])
            for idx, op in enumerate(ops):
                assignee = "operator1" if idx % 2 == 0 else "operator2"
                put("prodmanager", f"/api/production-operations/{op['id']}/assignment", {"assignedTo": assignee})
                if idx == 0:
                    post(assignee, f"/api/production-operations/{op['id']}/start", None)
                    post(assignee, f"/api/production-operations/{op['id']}/complete", {"completedQuantity": 100, "goodQuantity": 96, "rejectedQuantity": 4})
                elif idx == 1:
                    post(assignee, f"/api/production-operations/{op['id']}/start", None)
                    post("operator2", f"/api/incidents?productionOrderId={po_id}", {
                        "operationId": op["id"], "severity": "HIGH",
                        "description": "[DEMO-FULL] Buse blanc obstruée sur M-DTF-02, nettoyage effectué (4 rebuts)",
                    })
                    post("prodmanager", f"/api/incidents?productionOrderId={po_id}", {
                        "operationId": op["id"], "severity": "MEDIUM",
                        "description": "[DEMO-FULL] Tension film DTF légèrement instable en début de bobine",
                    })
            pi = post("sales", "/api/payments/intents", {"orderId": oid, "method": "COD"})
            # leave COD REQUIRES_PAYMENT so sales sees pending COD payment to collect!

    # 6) CONFIRMED (OF RELEASED) + PAUSED OF + CANCELLED order
    paused_existing = existing_orders.get("[DEMO-FULL] CMD En pause")
    o_pause = paused_existing or ensure_order("sales", "C-ATLAS", "[DEMO-FULL] CMD En pause", v_tshirt, 35, 6)
    if o_pause:
        oid = o_pause["id"]
        if not paused_existing:
            post("sales", f"/api/orders/{oid}/confirm", None)
        po_id = wait_po(oid)
        if not paused_existing:
            post("prodmanager", f"/api/production-orders/{po_id}/release", None)
            post("prodmanager", f"/api/production-orders/{po_id}/start", None)
            post("prodmanager", f"/api/production-orders/{po_id}/pause", None)
        existing_inc = {i.get("description") for i in items_of(get("prodmanager", f"/api/incidents?productionOrderId={po_id}&size=20"))}
        if "[DEMO-FULL] En attente validation couleur client BAT #2" not in existing_inc:
            post("prodmanager", f"/api/incidents?productionOrderId={po_id}", {
                "severity": "HIGH", "description": "[DEMO-FULL] En attente validation couleur client BAT #2",
            })
        if "[DEMO-FULL] Léger décalage marge film DTF" not in existing_inc:
            post("operator1", f"/api/incidents?productionOrderId={po_id}", {
                "severity": "LOW", "description": "[DEMO-FULL] Léger décalage marge film DTF",
            })

    if "[DEMO-FULL] CMD Confirmée" not in existing_orders:
        o = ensure_order("sales", "C-PART1", "[DEMO-FULL] CMD Confirmée", v_tshirt, 25, 8)
        if o:
            oid = o["id"]
            post("sales", f"/api/orders/{oid}/confirm", None)
            # Payment TEST_CARD FAILED then stays FAILED or REFUNDED sample
            pi = post("sales", "/api/payments/intents", {"orderId": oid, "method": "TEST_CARD"})
            if pi:
                post("sales", f"/api/payments/{pi['id']}/pay", {"cardNumber": "4000000000000002", "expMonth": 12, "expYear": 2030, "cvc": "123", "email": "salma.bennani@example.ma"})

    if "[DEMO-FULL] CMD Annulée" not in existing_orders:
        o = ensure_order("sales", "C-PART1", "[DEMO-FULL] CMD Annulée", v_hoodie, 15, 10)
        if o:
            oid = o["id"]
            pi = post("sales", "/api/payments/intents", {"orderId": oid, "method": "TEST_CARD"})
            if pi:
                post("sales", f"/api/payments/{pi['id']}/pay", {"cardNumber": "4242424242424242", "expMonth": 12, "expYear": 2030, "cvc": "123", "email": "salma.bennani@example.ma"})
                post("sales", f"/api/payments/{pi['id']}/refund", None)
            post("sales", f"/api/orders/{oid}/transition", {"toStatus": "CANCELLED", "comment": "Client a annulé avant lancement"})

    # 7) Customer portal orders (account 'customer' -> /api/orders/mine & /api/payments/mine)
    if "[DEMO-FULL] Portail Client Livrée" not in existing_orders:
        o = ensure_order("customer", "C-DEMO", "[DEMO-FULL] Portail Client Livrée", v_tshirt, 30, 5)
        if o:
            oid = o["id"]
            post("sales", f"/api/orders/{oid}/confirm", None)
            po_id = wait_po(oid)
            post("prodmanager", f"/api/production-orders/{po_id}/release", None)
            complete_all_ops(po_id, 30)
            post("quality", "/api/quality-inspections", {
                "productionOrderId": po_id, "orderId": oid, "inspectedQuantity": 30, "defectQuantity": 0,
                "result": "PASSED", "comments": "Commande portail client conforme",
            })
            post("sales", f"/api/orders/{oid}/transition", {"toStatus": "SHIPPED"})
            post("sales", f"/api/orders/{oid}/transition", {"toStatus": "DELIVERED"})
            pi = post("customer", "/api/payments/intents", {"orderId": oid, "method": "TEST_CARD"})
            if pi:
                post("customer", f"/api/payments/{pi['id']}/pay", {"cardNumber": "4242424242424242", "expMonth": 12, "expYear": 2030, "cvc": "123", "email": "customer@printflow.test"})

    if "[DEMO-FULL] Portail Client En cours" not in existing_orders:
        o = ensure_order("customer", "C-DEMO", "[DEMO-FULL] Portail Client En cours", v_hoodie, 20, 4)
        if o:
            oid = o["id"]
            post("sales", f"/api/orders/{oid}/confirm", None)
            po_id = wait_po(oid)
            post("prodmanager", f"/api/production-orders/{po_id}/release", None)
            post("prodmanager", f"/api/production-orders/{po_id}/start", None)
            post("customer", "/api/payments/intents", {"orderId": oid, "method": "COD"})

    if "[DEMO-FULL] Portail Client Brouillon" not in existing_orders:
        ensure_order("customer", "C-DEMO", "[DEMO-FULL] Portail Client Brouillon", v_tote, 50, 9)

    print("6/9 Seeding telemetry history, sensor metrics & maintenance orders...")
    machines = {m["code"]: m for m in items_of(get("maintenance", "/api/machines?size=50"))}
    for idx, (code, _, typ) in enumerate(machine_specs):
        m = machines.get(code)
        if not m:
            continue
        # Push multi-point history over last 2 hours + fresh latest signal
        base_t = 162.0 if typ == "DRYER" else (171.0 if typ == "PRESS" else (48.0 if typ == "DTF" else 31.0))
        st_final = "MAINTENANCE" if code == "M-CUT-01" else "RUNNING"
        for step in range(12):
            ts = (now_utc - datetime.timedelta(minutes=(11 - step) * 8)).strftime("%Y-%m-%dT%H:%M:%S.000Z")
            temp = round(base_t + math.sin(step + idx) * 2.2, 1)
            metrics = {
                "powerKw": round(1.8 + idx * 0.6 + (step % 3) * 0.15, 2),
                "vibrationMms": round(0.7 + (step % 4) * 0.18, 2),
                "humidityPct": round(46.0 + math.cos(step) * 3.0, 1),
            }
            if typ == "DTF":
                metrics.update({"inkW": 62 - idx * 14, "inkC": 78, "inkM": 71, "inkY": 84, "inkK": 80})
            elif typ in ("DRYER", "PRESS"):
                metrics["pressureBar"] = round(4.2 + (step % 2) * 0.2, 2)
            post("maintenance", "/api/telemetry", {
                "machineId": m["id"],
                "status": st_final if step == 11 else "RUNNING",
                "temperature": temp,
                "counter": 400 + idx * 80 + step * 5,
                "speed": 1.4 if st_final == "RUNNING" else 0.0,
                "cycleTimeSeconds": 28.0 + idx * 2,
                "recordedAt": ts,
                "metrics": metrics,
            })

    existing_maint = {mo.get("title"): mo for mo in items_of(get("maintenance", "/api/maintenance-orders?size=100"))}
    maint_specs = [
        ("M-DTF-02", "quality", "[DEMO-FULL] Nettoyage têtes blanc DTF-02", "Buse blanche partiellement bouchée après lot urgent", "HIGH", "IN_PROGRESS"),
        ("M-DRY-01", "maintenance", "[DEMO-FULL] Contrôle sonde thermique tunnel", "Vérification calibration thermocouple 160°C", "MEDIUM", "OPEN"),
        ("M-PRESS-01", "operator1", "[DEMO-FULL] Réglage pression vérin plateau", "Vérifier uniformité 4.2 bar sur plateau 40x50", "LOW", "OPEN"),
        ("M-CUT-01", "maintenance", "[DEMO-FULL] Remplacement lame plotter 45°", "Maintenance préventive hebdomadaire", "MEDIUM", "IN_PROGRESS"),
        ("M-DTF-01", "maintenance", "[DEMO-FULL] Vidange bac récupération encre", "Entretien périodique effectué et validé", "LOW", "DONE"),
    ]
    for mcode, reporter, title, desc, prio, target_st in maint_specs:
        if title in existing_maint or mcode not in machines:
            continue
        mo = post(reporter, "/api/maintenance-orders", {
            "machineId": machines[mcode]["id"], "title": title, "description": desc, "priority": prio,
        })
        if mo and target_st in ("IN_PROGRESS", "DONE"):
            post("maintenance", f"/api/maintenance-orders/{mo['id']}/status", {"status": "IN_PROGRESS"})
            if target_st == "DONE":
                post("maintenance", f"/api/maintenance-orders/{mo['id']}/status", {"status": "DONE"})

    print("7/9 Seeding notifications for all roles...")
    notif_specs = [
        (None, "WAREHOUSE", "STOCK_LOW", "WARNING", "[DEMO-FULL] Stock critique : Encre Blanche & Magenta", "INK-WHITE-1L (6/10) et INK-MAGENTA-1L (4/8) sous le seuil.", "/stocks", "demo-full:stock-low"),
        (None, "QUALITY", "QUALITY_FAILED", "CRITICAL", "[DEMO-FULL] Contrôle qualité FAILED", "Lot SafeWork : 6 défauts détectés (décollement poudre).", "/inspections", "demo-full:qc-fail"),
        (None, "PRODUCTION_MANAGER", "OF_LATE", "CRITICAL", "[DEMO-FULL] OF urgent en retard", "La commande urgente Demo Textile SARL a dépassé son échéance.", "/production", "demo-full:of-late"),
        (None, "OPERATOR", "TASK_READY", "INFO", "[DEMO-FULL] Nouvelles opérations affectées", "Opérations prêtes dans Mes tâches (RG11 actif).", "/my-tasks", "demo-full:op-ready"),
        (None, "SALES", "PAYMENT_PENDING", "WARNING", "[DEMO-FULL] Encaissements en attente", "Un virement bancaire et un paiement COD attendent validation.", "/payments", "demo-full:pay-pending"),
        (None, "MAINTENANCE", "MACHINE_MAINT", "WARNING", "[DEMO-FULL] Maintenance M-DTF-02 et M-CUT-01", "2 interventions en cours et 2 demandes ouvertes.", "/maintenance", "demo-full:maint-open"),
        (None, "MANAGER", "WEEKLY_KPI", "INFO", "[DEMO-FULL] Synthèse hebdo atelier prête", "Consultez le tableau de bord et les exports PDF/CSV.", "/", "demo-full:mgr-kpi"),
        (None, "ADMIN", "SYSTEM_OK", "SUCCESS", "[DEMO-FULL] Environnement démo initialisé", "Toutes les sections PrintFlow disposent de données de test.", "/users", "demo-full:admin-ok"),
        ("customer", None, "ORDER_SHIPPED", "SUCCESS", "[DEMO-FULL] Commande prête / livrée", "Votre commande Portail Client Livrée est disponible.", "/my-orders", "demo-full:cust-order"),
    ]
    for ruser, rrole, ntype, sev, title, body, link, dkey in notif_specs:
        post("admin", "/api/notifications", {
            "recipientUser": ruser, "recipientRole": rrole, "type": ntype,
            "severity": sev, "title": title, "body": body, "link": link,
            "dedupKey": dkey, "source": "demo-seed",
        })
    put("manager", "/api/notifications/preferences/WEEKLY_KPI", {"muted": False})

    print("8/9 Seeding communication channels, DMs, Agile boards/sprints/tasks & planning...")
    staff_users = ["admin", "manager", "sales", "prodmanager", "operator1", "operator2", "warehouse", "quality", "maintenance"]
    for u in staff_users:
        get(u, "/api/comm/channels")

    existing_chans = {c["name"]: c for c in items_of(get("admin", "/api/comm/channels"))}
    group_specs = [
        ("Atelier DTF", "Coordination production et opérateurs", ["prodmanager", "operator1", "operator2", "quality"],
         [("prodmanager", "Bonjour l'équipe, priorité aujourd'hui sur l'OF urgent de Demo Textile SARL."),
          ("operator1", "Préparation terminée (96 bonnes pièces, 4 rebuts enregistrés)."),
          ("operator2", "Impression en cours sur M-DTF-02 après nettoyage buse blanche.")]),
        ("Qualité & Maintenance", "Suivi défauts, calibrage et interventions machines", ["quality", "maintenance", "prodmanager"],
         [("quality", "Alerte sur le lot SafeWork : 4 cas de décollement poudre constatés."),
          ("maintenance", "Je vérifie la température réelle du tunnel M-DRY-01 et la pression plateau.")]),
        ("Logistique & Stock", "Réceptions, alertes seuil bas et expéditions", ["warehouse", "sales", "manager"],
         [("warehouse", "Attention : Encre Blanche 1L et Magenta 1L passées sous le seuil minimum."),
          ("sales", "Merci, j'attends la livraison du lot GreenMarket Bio pour facturer le COD.")]),
        ("Commercial & Devis", "Suivi devis clients et validation BAT", ["sales", "manager", "admin"],
         [("sales", "2 devis envoyés (CasaBlues et GreenMarket), 3 visuels PENDING à valider.")]),
    ]
    for cname, topic, members, msgs in group_specs:
        ch = existing_chans.get(cname)
        if not ch:
            ch = post("manager", "/api/comm/channels", {"name": cname, "topic": topic, "members": members})
            if ch:
                for author, body in msgs:
                    post(author, f"/api/comm/channels/{ch['id']}/messages", {"body": body})

    # DMs (ensure conversation exists and has initial message if empty)
    dm_pairs = [
        ("manager", "prodmanager", "Peux-tu prioriser la commande urgente Demo Textile SARL avant 17h ?"),
        ("sales", "warehouse", "Le client Bio passe récupérer ses 60 tote bags cet après-midi."),
        ("operator1", "quality", "Tu peux jeter un oeil sur le premier tirage CasaBlues avant la série ?"),
    ]
    for u1, u2, text in dm_pairs:
        dm = post(u1, "/api/comm/channels/direct", {"username": u2})
        if dm and not items_of(get(u1, f"/api/comm/channels/{dm['id']}/messages?limit=5")):
            post(u1, f"/api/comm/channels/{dm['id']}/messages", {"body": text})

    # Agile boards, sprints, tasks, comments
    boards = {b["name"]: b for b in items_of(get("manager", "/api/comm/agile/boards"))}
    b_prod = boards.get("Production Atelier") or post("manager", "/api/comm/agile/boards", {
        "name": "Production Atelier", "description": "Suivi des ordres de fabrication, réassorts et expéditions",
    })
    b_qual = boards.get("Qualité & Maintenance") or post("manager", "/api/comm/agile/boards", {
        "name": "Qualité & Maintenance", "description": "Actions correctives qualité et maintenance préventive",
    })

    if b_prod:
        sprints = items_of(get("manager", f"/api/comm/agile/boards/{b_prod['id']}/sprints"))
        if not sprints:
            s_closed = post("manager", f"/api/comm/agile/boards/{b_prod['id']}/sprints", {
                "name": "Sprint Semaine -1", "goal": "Clôturer commandes Atlas & CasaBlues",
                "startDate": (today - datetime.timedelta(days=10)).isoformat(),
                "endDate": (today - datetime.timedelta(days=3)).isoformat(),
            })
            if s_closed:
                post("manager", f"/api/comm/agile/sprints/{s_closed['id']}/start", None)
                post("manager", f"/api/comm/agile/sprints/{s_closed['id']}/close", None)
            s_active = post("manager", f"/api/comm/agile/boards/{b_prod['id']}/sprints", {
                "name": "Sprint Atelier Courant", "goal": "Livrer lots prioritaires et réapprovisionner encres",
                "startDate": today.isoformat(),
                "endDate": (today + datetime.timedelta(days=10)).isoformat(),
            })
            if s_active:
                post("manager", f"/api/comm/agile/sprints/{s_active['id']}/start", None)
            post("manager", f"/api/comm/agile/boards/{b_prod['id']}/sprints", {
                "name": "Sprint Prochain", "goal": "Préparation salon textile",
                "startDate": (today + datetime.timedelta(days=11)).isoformat(),
                "endDate": (today + datetime.timedelta(days=21)).isoformat(),
            })
            sprints = items_of(get("manager", f"/api/comm/agile/boards/{b_prod['id']}/sprints"))
        active_sp = next((s for s in sprints if s["status"] == "ACTIVE"), sprints[0] if sprints else None)
        existing_tasks = {t["title"] for t in items_of(get("manager", f"/api/comm/agile/boards/{b_prod['id']}/tasks"))}
        prod_tasks = [
            ("[DEMO-FULL] Réapprovisionner Encre Blanche & Magenta", "Commander 20L encre blanche + 10L magenta", "URGENT", 5, "warehouse", 1, "TODO", "Stock bas confirmé sur /stocks."),
            ("[DEMO-FULL] Finaliser impression lot Demo Textile", "Terminer passe DTF sur M-DTF-02 (96 pcs dispo)", "HIGH", 3, "operator2", 0, "DOING", "Impression à 60% sur M-DTF-02."),
            ("[DEMO-FULL] Préparer expédition Bio Tote Bags", "Vérifier étiquetage + encaissement COD", "MEDIUM", 2, "sales", 2, "REVIEW", "Client prévenu pour passage à 15h."),
            ("[DEMO-FULL] Valider 3 visuels BAT en attente", "Contrôler DPI et transparence fond PNG/SVG", "MEDIUM", 2, "sales", 1, "TODO", None),
            ("[DEMO-FULL] Expédition Atlas Trail 80 T-shirts", "Bon de livraison édité et remis transporteur", "HIGH", 3, "warehouse", -1, "DONE", "Livré avec 0 casse transport."),
        ]
        for title, desc, prio, pts, assignee, due_d, st, comment in prod_tasks:
            if title in existing_tasks:
                continue
            tk = post("prodmanager", f"/api/comm/agile/boards/{b_prod['id']}/tasks", {
                "title": title, "description": desc, "priority": prio, "points": pts,
                "assignee": assignee, "dueDate": (today + datetime.timedelta(days=due_d)).isoformat(),
                "sprintId": active_sp["id"] if active_sp else None,
            })
            if tk:
                if st != "TODO":
                    post(assignee, f"/api/comm/agile/tasks/{tk['id']}/move", {"status": st})
                if comment:
                    post(assignee, f"/api/comm/agile/tasks/{tk['id']}/comments", {"body": comment})

    if b_qual:
        existing_qt = {t["title"] for t in items_of(get("manager", f"/api/comm/agile/boards/{b_qual['id']}/tasks"))}
        qual_tasks = [
            ("[DEMO-FULL] Reprendre 6 vestes SafeWork (décollement)", "Vérifier température tunnel 165°C et temps pressage 15s", "URGENT", 5, "quality", 1, "DOING", "Test adhésion programmé ce matin."),
            ("[DEMO-FULL] Calibrer thermocouple M-DRY-01", "Comparer consigne automate vs sonde externe", "HIGH", 3, "maintenance", 2, "TODO", "Équipement de mesure prêt."),
            ("[DEMO-FULL] Changer lame plotter M-CUT-01", "Lame 45° neuve montée et testée", "MEDIUM", 2, "maintenance", 0, "REVIEW", None),
        ]
        for title, desc, prio, pts, assignee, due_d, st, comment in qual_tasks:
            if title in existing_qt:
                continue
            tk = post("quality", f"/api/comm/agile/boards/{b_qual['id']}/tasks", {
                "title": title, "description": desc, "priority": prio, "points": pts,
                "assignee": assignee, "dueDate": (today + datetime.timedelta(days=due_d)).isoformat(),
            })
            if tk:
                if st != "TODO":
                    post(assignee, f"/api/comm/agile/tasks/{tk['id']}/move", {"status": st})
                if comment:
                    post(assignee, f"/api/comm/agile/tasks/{tk['id']}/comments", {"body": comment})

    # Planning events + sync production orders
    existing_events = {e["title"] for e in items_of(get("manager", "/api/comm/planning"))}
    plan_specs = [
        ("MEETING", "[DEMO-FULL] Point production hebdomadaire", "Revue charge machines, urgences et stock", 1, 9, 10, "Salle Atelier", ["prodmanager", "operator1", "quality", "warehouse"]),
        ("MAINTENANCE", "[DEMO-FULL] Maintenance tunnel M-DRY-01", "Calibration sonde thermique + nettoyage tapis", 2, 14, 16, "Zone Séchage", ["maintenance", "prodmanager"]),
        ("DELIVERY", "[DEMO-FULL] Enlèvement lot GreenMarket Bio", "60 tote bags + règlement COD", 0, 15, 16, "Quai Expédition", ["sales", "warehouse"]),
        ("MEETING", "[DEMO-FULL] Validation BAT clients B2B", "Revue des 3 visuels en attente", 3, 11, 12, "Bureau Commercial", ["sales", "manager"]),
        ("OTHER", "[DEMO-FULL] Inventaire tournant encres & films", "Comptage physique avec scan QR mobile", 4, 16, 18, "Magasin Stock", ["warehouse", "admin"]),
    ]
    for kind, title, desc, day_off, h1, h2, loc, attendees in plan_specs:
        if title in existing_events:
            continue
        day = datetime.datetime.combine(today + datetime.timedelta(days=day_off), datetime.time.min)
        s_ms = int((day + datetime.timedelta(hours=h1)).timestamp() * 1000)
        e_ms = int((day + datetime.timedelta(hours=h2)).timestamp() * 1000)
        post("manager", "/api/comm/planning", {
            "kind": kind, "title": title, "description": desc,
            "startAt": s_ms, "endAt": e_ms, "location": loc, "attendees": attendees,
        })
    post("prodmanager", "/api/comm/planning/sync-production", None)

    print("9/9 Exhaustive DEMO_SEED completed!")


if __name__ == "__main__":
    main()
