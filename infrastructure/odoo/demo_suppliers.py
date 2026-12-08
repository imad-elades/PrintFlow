#!/usr/bin/env python3
"""DÉMO UNIQUEMENT — joue l'acheteur dans Odoo : définit des fournisseurs FICTIFS pour les matières PrintFlow (flux F3).

En vrai, les fournisseurs sont saisis par l'acheteur dans Odoo (CADRAGE §7 Q4 : Odoo est maître des fournisseurs) :
Achats > Produits > <SKU> > onglet Achats. Ce script fait la même chose pour la démo, avec des noms et des prix inventés,
tous marqués « démo ». Il ne touche qu'aux produits que le connecteur a déjà copiés (matières passées en alerte) et
n'ajoute un fournisseur qu'à un produit qui n'en a aucun : relançable sans risque.

Usage (racine du dépôt, Odoo démarré, connecteur déjà passé une fois) : python3 infrastructure/odoo/demo_suppliers.py
Compte utilisé : admin (ODOO_ADMIN_PASSWORD), comme un acheteur ; pas le compte du connecteur.
"""
import json, os, re, sys, urllib.request

# Préfixe de SKU PrintFlow -> (fournisseur fictif, prix unitaire MAD HT, quantité minimale, délai en jours)
DEMO = [
    ("INK-", ("Encres DTF Démo SARL", 180.0, 5, 3)),
    ("FILM-", ("Films & Poudres Démo", 950.0, 1, 5)),
    ("POWDER-", ("Films & Poudres Démo", 140.0, 5, 5)),
    ("TSHIRT-", ("Textile Démo Maroc", 28.0, 50, 7)),
    ("HOODIE-", ("Textile Démo Maroc", 95.0, 20, 7)),
    ("CAP-", ("Textile Démo Maroc", 35.0, 20, 7)),
    ("TOTE-", ("Textile Démo Maroc", 18.0, 50, 7)),
    ("BAG-", ("Emballages Démo", 0.6, 500, 4)),
]


def load_env(path=".env"):
    if os.path.isfile(path):
        for k, v in re.findall(r"^([A-Z_]+)=(.*)$", open(path, encoding="utf-8").read(), re.M):
            os.environ.setdefault(k, v)


def rpc(url, service, method, *args):
    body = json.dumps({"jsonrpc": "2.0", "method": "call", "params": {"service": service, "method": method, "args": list(args)}}).encode()
    res = json.load(urllib.request.urlopen(urllib.request.Request(url + "/jsonrpc", body, {"Content-Type": "application/json"}), timeout=30))
    if "error" in res:
        raise RuntimeError(res["error"]["data"].get("message", res["error"]))
    return res["result"]


def main():
    load_env()
    url = f"http://localhost:{os.getenv('ODOO_HOST_PORT', '8069')}"
    db, pwd = os.getenv("ODOO_DB_NAME", "printflow"), os.environ["ODOO_ADMIN_PASSWORD"]
    uid = rpc(url, "common", "authenticate", db, "admin", pwd, {})
    if not uid:
        sys.exit("Authentification admin refusée : vérifier ODOO_ADMIN_PASSWORD dans .env")
    call = lambda model, method, *a, **kw: rpc(url, "object", "execute_kw", db, uid, pwd, model, method, list(a), kw)
    morocco = call("res.country", "search", [["code", "=", "MA"]], limit=1)

    vendors = {}

    def vendor(name):
        if name not in vendors:
            found = call("res.partner", "search", [["name", "=", name], ["supplier_rank", ">", 0]], limit=1)
            vendors[name] = found[0] if found else call("res.partner", "create", {
                "name": name, "is_company": True, "supplier_rank": 1, "country_id": morocco[0] if morocco else False,
                "lang": "fr_FR", "comment": "<p>Fournisseur FICTIF pour la démo PrintFlow × Odoo (infrastructure/odoo/demo_suppliers.py).</p>"})
        return vendors[name]

    products = call("product.product", "search_read", [["default_code", "!=", False], ["purchase_ok", "=", True]],
                    fields=["default_code", "name", "product_tmpl_id", "seller_ids"])
    if not products:
        print("Aucun produit PrintFlow dans Odoo : lancer d'abord le connecteur (il copie les matières en alerte).")
        return
    for p in products:
        rule = next((r for prefix, r in DEMO if p["default_code"].startswith(prefix)), None)
        if rule is None:
            print(f"  [--] {p['default_code']} : pas de fournisseur de démo prévu")
        elif p["seller_ids"]:
            print(f"  [OK] {p['default_code']} : a déjà un fournisseur, rien changé")
        else:
            name, price, min_qty, delay = rule
            call("product.supplierinfo", "create", {"partner_id": vendor(name), "product_tmpl_id": p["product_tmpl_id"][0],
                                                    "price": price, "min_qty": min_qty, "delay": delay})
            print(f"  [+] {p['default_code']} : fournisseur « {name} », {price} MAD HT, minimum {min_qty}, délai {delay} j")
    print("Fait. Au prochain passage du connecteur, les matières en alerte deviennent des demandes de prix brouillon.")


if __name__ == "__main__":
    main()
