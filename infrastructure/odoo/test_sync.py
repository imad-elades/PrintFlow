#!/usr/bin/env python3
"""Test de bout en bout de la synchronisation PrintFlow -> Odoo, à travers les services de toute l'équipe.

Fait vivre une vraie commande dans PrintFlow, rôle par rôle, comme dans l'atelier :
  magasin (matière + réception) -> commercial (client avec adresse et ICE, produit, maquette, devis, commande)
  -> chef de production (ordre de fabrication, besoins, lancement) -> opérateur (opérations)
  -> qualité (contrôle) -> commercial (expédition, livraison)
puis vérifie ce que le connecteur en a fait dans Odoo : facture brouillon, client (ICE, adresse, délai de paiement),
HT = total PrintFlow, TVA 20 %, TTC ; et que le flux F2 la voit.

  python3 infrastructure/odoo/test_sync.py            # depuis la racine du dépôt ; lit .env
  python3 infrastructure/odoo/test_sync.py --payer    # en plus, joue le comptable dans Odoo : valide la facture et
                                                      # encaisse la moitié -> F2 doit passer PARTIAL (numéro légal attribué)

Relançable : tout ce qui est créé porte [TEST-ODOO] et un suffixe unique ; rien d'existant n'est modifié.
Prérequis : stack PrintFlow + Odoo + connecteur actif (ODOO_ENABLED=true). Lecture seule sur Odoo sans --payer.
Code de sortie 0 seulement si toutes les vérifications passent.
"""
import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from decimal import Decimal

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))


def load_env():
    env = {}
    path = os.path.join(ROOT, ".env")
    if os.path.exists(path):
        for line in open(path, encoding="utf-8"):
            line = line.strip()
            if line and not line.startswith("#") and "=" in line:
                k, v = line.split("=", 1)
                env[k.strip()] = v.strip().strip('"').strip("'")
    env.update({k: v for k, v in os.environ.items() if k.startswith(("ODOO_", "DEMO_", "KEYCLOAK_", "GATEWAY_", "CONNECTOR_"))})
    return env


ENV = load_env()
KC = ENV.get("KEYCLOAK_URL", "http://localhost:9080")
GW = ENV.get("GATEWAY_URL", "http://localhost:8080")
CONNECTOR = ENV.get("CONNECTOR_URL", "http://localhost:8094")
ODOO = f"http://localhost:{ENV.get('ODOO_HOST_PORT', '8069')}"
DB = ENV.get("ODOO_DB_NAME", "printflow")
SUFFIX = str(int(time.time()))[-7:]
TAG = f"[TEST-ODOO {SUFFIX}]"

results = []
_tokens = {}


# ---------------------------------------------------------------- affichage
def ok(label, detail=""):
    results.append((label, True))
    print(f"  \033[32mOK\033[0m  {label}" + (f"  ({detail})" if detail else ""))


def ko(label, detail=""):
    results.append((label, False))
    print(f"  \033[31mKO\033[0m  {label}" + (f"  ({detail})" if detail else ""))


def check(label, condition, detail=""):
    (ok if condition else ko)(label, detail)
    return condition


def section(title):
    print(f"\n\033[1m{title}\033[0m")


# ---------------------------------------------------------------- PrintFlow (gateway + Keycloak)
def token(user):
    if user not in _tokens:
        data = urllib.parse.urlencode({"grant_type": "password", "client_id": "printflow-cli", "username": user,
                                       "password": ENV["DEMO_PASSWORD"]}).encode()
        req = urllib.request.Request(f"{KC}/realms/PRINTFLOW/protocol/openid-connect/token", data=data)
        _tokens[user] = json.load(urllib.request.urlopen(req, timeout=15))["access_token"]
    return _tokens[user]


def api(user, method, path, body=None):
    data = json.dumps(body).encode() if body is not None else None
    headers = {"Authorization": f"Bearer {token(user)}", "Content-Type": "application/json"}
    req = urllib.request.Request(GW + path, data=data, method=method, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            raw = r.read()
            return json.loads(raw) if raw else None
    except urllib.error.HTTPError as e:
        raise RuntimeError(f"{user} {method} {path} -> HTTP {e.code}: {e.read().decode(errors='replace')[:300]}") from None


def step(label, fn):
    try:
        value = fn()
        ok(label)
        return value
    except Exception as e:  # noqa: BLE001 - on veut le message, pas la pile
        ko(label, str(e))
        summary()


# ---------------------------------------------------------------- Odoo (JSON-RPC, API externe officielle)
def odoo(login, password, model, method, args, kwargs=None):
    def call(service, meth, a):
        body = json.dumps({"jsonrpc": "2.0", "method": "call",
                           "params": {"service": service, "method": meth, "args": a}}).encode()
        r = json.load(urllib.request.urlopen(urllib.request.Request(f"{ODOO}/jsonrpc", body,
                                                                    {"Content-Type": "application/json"}), timeout=30))
        if "error" in r:
            raise RuntimeError(r["error"]["data"].get("message", r["error"]["message"]))
        return r["result"]
    uid = call("common", "authenticate", [DB, login, password, {}])
    if not uid:
        raise RuntimeError(f"Odoo refuse la connexion de {login}")
    return call("object", "execute_kw", [DB, uid, password, model, method, args, kwargs or {}])


def as_connector(model, method, args, kwargs=None):
    return odoo(ENV.get("ODOO_CONNECTOR_LOGIN", "printflow-connector"), ENV["ODOO_CONNECTOR_PASSWORD"], model, method, args, kwargs)


def as_accountant(model, method, args, kwargs=None):
    return odoo("admin", ENV["ODOO_ADMIN_PASSWORD"], model, method, args, kwargs)


def connector_page(path):
    """Les pages du connecteur ; en mode jwt, avec un jeton manager."""
    req = urllib.request.Request(CONNECTOR + path)
    try:
        return json.load(urllib.request.urlopen(req, timeout=10))
    except urllib.error.HTTPError as e:
        if e.code != 401:
            raise
        req.add_header("Authorization", f"Bearer {token('manager')}")
        return json.load(urllib.request.urlopen(req, timeout=10))


def wait_for(label, fn, timeout_s):
    start = time.time()
    while time.time() - start < timeout_s:
        value = fn()
        if value:
            return value, time.time() - start
        time.sleep(2)
    return None, time.time() - start


def summary():
    passed = sum(1 for _, good in results if good)
    print(f"\n\033[1m{passed} / {len(results)} vérifications OK\033[0m" + ("" if passed == len(results) else "  \033[31m(voir les KO)\033[0m"))
    sys.exit(0 if passed == len(results) else 1)


# ---------------------------------------------------------------- scénario
def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--payer", action="store_true", help="valider la facture et encaisser la moitié dans Odoo (F2)")
    parser.add_argument("--qty", type=int, default=50, help="quantité commandée (défaut 50)")
    args = parser.parse_args()
    for var in ("DEMO_PASSWORD", "ODOO_CONNECTOR_PASSWORD") + (("ODOO_ADMIN_PASSWORD",) if args.payer else ()):
        if not ENV.get(var):
            sys.exit(f"{var} manquant (dans .env ou l'environnement)")
    qty = args.qty
    print(f"Test de synchronisation PrintFlow -> Odoo {TAG}")

    section("0. Avant de commencer")
    status = step("connecteur joignable", lambda: connector_page("/status"))
    if not check("connecteur activé (ODOO_ENABLED=true)", status.get("enabled") is True):
        summary()
    interval = status.get("intervalSeconds", 15)
    flows = (status.get("monitoring") or {}).get("flows", {})
    if flows:
        check("supervision : flux factures UP", flows.get("invoices", {}).get("status") in ("UP", "STARTING"),
              flows.get("invoices", {}).get("status"))
    for user in ("warehouse", "sales", "prodmanager", "operator1", "quality"):
        step(f"connexion Keycloak de « {user} »", lambda u=user: token(u))

    section("1. Magasin : la matière")
    mat = step("créer la matière (T-shirt blanc)", lambda: api("warehouse", "POST", "/api/materials", {
        "sku": f"TEST-ODOO-TSHIRT-{SUFFIX}", "name": f"T-shirt blanc M {TAG}", "category": "BLANK_GARMENT",
        "unit": "pcs", "minThreshold": 10}))
    step(f"réceptionner {qty * 4} pièces", lambda: api("warehouse", "POST", "/api/stock-movements", {
        "materialId": mat["id"], "type": "RECEIPT", "quantity": qty * 4, "reason": f"{TAG} réception"}))

    section("2. Commercial : client, produit, maquette, devis, commande")
    ice = ("990" + SUFFIX + "00000")[:15]
    cust = step("créer le client (avec ICE)", lambda: api("sales", "POST", "/api/customers", {
        "customerCode": f"C-TEST-ODOO-{SUFFIX}", "type": "BUSINESS", "displayName": f"Client Test Odoo {SUFFIX} SARL",
        "email": f"test{SUFFIX}@example.test", "phone": "+212 5 22 00 00 00", "ice": ice}))
    step("adresse de facturation", lambda: api("sales", "POST", "/api/addresses", {
        "customerId": cust["id"], "label": "Siège", "street": "12 rue du Test (adresse fictive)", "postalCode": "20250",
        "city": "Casablanca", "country": "Maroc", "billing": True}))
    prod = step("créer le produit", lambda: api("sales", "POST", "/api/products", {
        "reference": f"TS-TEST-ODOO-{SUFFIX}", "name": "T-shirt coton 180g imprimé", "category": "TSHIRT", "basePrice": 45}))
    var = step("variante M / noir", lambda: api("sales", "POST", "/api/product-variants", {
        "productId": prod["id"], "sku": f"TS-TEST-ODOO-{SUFFIX}-M-BLK", "size": "M", "color": "Noir", "extraPrice": 0}))
    art = step("maquette du client", lambda: api("sales", "POST", "/api/artworks", {"customerId": cust["id"], "name": f"Logo {TAG}"}))
    ver = step("version 1 de la maquette", lambda: api("sales", "POST", "/api/artwork-versions", {
        "artworkId": art["id"], "versionNumber": 1, "fileUrl": "https://files.example.test/logo-test.png"}))

    def quote_to_order():
        q = api("sales", "POST", "/api/quotes", {"customerId": cust["id"], "lines": [
            {"productVariantId": var["id"], "quantity": qty, "artworkVersionId": ver["id"]}]})
        api("sales", "POST", f"/api/quotes/{q['quote']['id']}/send")
        return api("sales", "POST", f"/api/quotes/{q['quote']['id']}/accept")
    order = step(f"devis de {qty} T-shirts envoyé et accepté -> commande", quote_to_order)
    oid = order["order"]["id"]
    number = order["order"]["orderNumber"]
    print(f"      commande {number}")
    step("maquette approuvée", lambda: api("sales", "POST", f"/api/artwork-versions/{ver['id']}/approve", {"comment": TAG}))
    step("commande confirmée", lambda: api("sales", "POST", f"/api/orders/{oid}/confirm"))

    section("3. Production : ordre de fabrication, opérations, qualité")
    po_id = api("sales", "GET", f"/api/orders/{oid}")["order"]["productionOrderId"]
    check("ordre de fabrication créé par la confirmation", po_id is not None)
    step("besoins en matière", lambda: api("prodmanager", "PUT", f"/api/production-orders/{po_id}/requirements",
                                           {"items": [{"materialId": mat["id"], "quantity": qty}]}))
    step("lancement (réservation du stock)", lambda: api("prodmanager", "POST", f"/api/production-orders/{po_id}/release"))
    started = step("démarrage de la production", lambda: api("prodmanager", "POST", f"/api/production-orders/{po_id}/start"))

    def run_operations():
        for op in started["operations"]:   # RG11 : chaque opération reçoit les bonnes pièces de la précédente
            api("prodmanager", "PUT", f"/api/production-operations/{op['id']}/assignment", {"assignedTo": "operator1"})
            api("operator1", "POST", f"/api/production-operations/{op['id']}/start")
            api("operator1", "POST", f"/api/production-operations/{op['id']}/complete",
                {"completedQuantity": qty, "goodQuantity": qty, "rejectedQuantity": 0})
        return len(started["operations"])
    n_ops = step("opérations faites par l'opérateur affecté", run_operations)
    print(f"      {n_ops} opération(s)")
    check("commande en contrôle qualité", api("sales", "GET", f"/api/orders/{oid}")["order"]["status"] == "QUALITY_CHECK")
    step("contrôle qualité réussi", lambda: api("quality", "POST", "/api/quality-inspections", {
        "productionOrderId": po_id, "orderId": oid, "inspectedQuantity": qty, "defectQuantity": 0, "result": "PASSED",
        "defects": []}))
    check("commande prête (READY)", api("sales", "GET", f"/api/orders/{oid}")["order"]["status"] == "READY")

    section("4. Expédition et livraison")
    step("expédiée (SHIPPED)", lambda: api("sales", "POST", f"/api/orders/{oid}/transition", {"toStatus": "SHIPPED", "comment": TAG}))
    step("livrée (DELIVERED)", lambda: api("sales", "POST", f"/api/orders/{oid}/transition", {"toStatus": "DELIVERED", "comment": TAG}))
    delivered = api("sales", "GET", f"/api/orders/{oid}")["order"]
    total = Decimal(str(delivered["totalAmount"]))
    print(f"      total PrintFlow : {total} MAD")

    section(f"5. F1 : la facture dans Odoo (le connecteur passe toutes les {interval} s)")
    fields = ["name", "state", "partner_id", "invoice_origin", "amount_untaxed", "amount_tax", "amount_total",
              "currency_id", "invoice_payment_term_id", "invoice_line_ids", "payment_state"]

    def find_invoice():
        found = as_connector("account.move", "search_read",
                             [[["move_type", "=", "out_invoice"], ["invoice_origin", "=", number]]], {"fields": fields})
        return found[0] if found else None
    inv, waited = wait_for("facture", find_invoice, timeout_s=max(90, interval * 4))
    if not check("facture créée dans Odoo", inv is not None, f"{waited:.0f} s après la livraison" if inv else "rien après 90 s"):
        summary()
    check("une seule facture pour la commande",
          as_connector("account.move", "search_count", [[["move_type", "=", "out_invoice"], ["invoice_origin", "=", number]]]) == 1)
    check("brouillon (le comptable valide)", inv["state"] == "draft", inv["state"])
    check("en dirhams", inv["currency_id"][1] == "MAD", inv["currency_id"][1])
    untaxed, tax, ttc = (Decimal(str(inv[k])) for k in ("amount_untaxed", "amount_tax", "amount_total"))
    prices_ttc = ENV.get("ODOO_PRICES_INCLUDE_TAX", "false").lower() == "true"
    if prices_ttc:
        check("TTC Odoo = total PrintFlow (prix TTC)", ttc == total, f"{ttc} / {total}")
    else:
        check("HT Odoo = total PrintFlow (prix HT)", untaxed == total, f"{untaxed} / {total}")
    check("TVA 20 %", abs(tax - (untaxed * Decimal("0.20"))) < Decimal("0.02"), f"{tax} MAD")
    check("TTC = HT + TVA", ttc == untaxed + tax, f"{ttc} MAD")
    lines = as_connector("account.move.line", "read", [inv["invoice_line_ids"]], {"fields": ["name", "quantity", "price_unit", "display_type"]})
    product_lines = [l for l in lines if l["display_type"] == "product"]
    check("ligne(s) de facture", len(product_lines) >= 1,
          "; ".join(f"{l['name'][:40]} × {l['quantity']:g} à {l['price_unit']:g}" for l in product_lines))
    term_days = ENV.get("ODOO_PAYMENT_TERM_DAYS", "30")
    check("délai de paiement", bool(inv["invoice_payment_term_id"]),
          inv["invoice_payment_term_id"][1] if inv["invoice_payment_term_id"] else f"aucun (attendu {term_days} jours)")

    partner = as_connector("res.partner", "read", [[inv["partner_id"][0]]],
                           {"fields": ["name", "ref", "company_registry", "street", "zip", "city", "country_id", "email"]})[0]
    check("client copié (nom et code)", partner["ref"] == f"C-TEST-ODOO-{SUFFIX}", f"{partner['name']} / {partner['ref']}")
    check("ICE du client", partner["company_registry"] == ice, str(partner["company_registry"]))
    check("adresse de facturation", partner["street"] == "12 rue du Test (adresse fictive)" and partner["city"] == "Casablanca"
          and partner["zip"] == "20250", f"{partner['street']}, {partner['zip']} {partner['city']}")
    check("pays Maroc", bool(partner["country_id"]) and partner["country_id"][1] in ("Morocco", "Maroc"),
          partner["country_id"][1] if partner["country_id"] else "aucun")

    section("6. F2 : le connecteur voit la facture")

    def seen_by_f2(expected):
        snap = connector_page("/invoices")
        for i in snap.get("invoices", []):
            if i["orderNumber"] == number and i["status"] in expected:
                return i
        return None
    seen, waited = wait_for("F2", lambda: seen_by_f2(("DRAFT",)), timeout_s=max(60, interval * 3))
    check("/invoices : DRAFT", seen is not None, f"{waited:.0f} s" if seen else "pas vu")

    if args.payer:
        section("7. Le comptable valide et encaisse la moitié (Odoo, compte admin)")
        step("facture validée", lambda: as_accountant("account.move", "action_post", [[inv["id"]]]))
        posted = as_accountant("account.move", "read", [[inv["id"]]], {"fields": ["name", "amount_residual"]})[0]
        print(f"      numéro légal : {posted['name']}")
        half = round(float(posted["amount_residual"]) / 2, 2)

        def pay():
            ctx = {"context": {"active_model": "account.move", "active_ids": [inv["id"]]}}
            wizard = as_accountant("account.payment.register", "create", [{"amount": half}], ctx)
            return as_accountant("account.payment.register", "action_create_payments", [[wizard]], ctx)
        step(f"acompte de {half} MAD enregistré", pay)
        seen, waited = wait_for("F2", lambda: seen_by_f2(("PARTIAL", "IN_PAYMENT")), timeout_s=max(60, interval * 3))
        check("/invoices : PARTIAL (ou IN_PAYMENT)", seen is not None,
              f"{seen['status']}, reste {seen['amountResidual']} MAD, {waited:.0f} s" if seen else "pas vu")

    section("Supervision")
    final = connector_page("/status")
    flows = (final.get("monitoring") or {}).get("flows", {})
    if flows:
        check("flux factures toujours UP", flows.get("invoices", {}).get("status") == "UP", flows.get("invoices", {}).get("status"))
    check("dernier passage sans erreur", final.get("lastRun", {}).get("runError") is None, str(final.get("lastRun", {}).get("runError")))
    print(f"\nCommande {number} · client C-TEST-ODOO-{SUFFIX} · à retrouver dans Odoo : Facturation › Clients › Factures")
    summary()


if __name__ == "__main__":
    main()
