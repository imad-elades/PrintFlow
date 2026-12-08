#!/usr/bin/env python3
"""Vérifie la base Odoo de PrintFlow PAR L'API (JSON-RPC), avec l'utilisateur technique du connecteur.
Usage (depuis la racine du dépôt) : python3 infrastructure/odoo/verify.py
Contrôles : authentification, société Maroc/MAD, TVA 20 %, modules autorisés présents, modules interdits absents,
droits du connecteur (création contact + produit + facture brouillon, puis nettoyage)."""
import json, os, re, sys, urllib.request

ALLOWED = ["account", "l10n_ma", "purchase", "contacts"]
FORBIDDEN = ["mrp", "stock", "sale", "sale_management", "quality", "maintenance", "purchase_stock"]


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
    db, login, pwd = os.getenv("ODOO_DB_NAME", "printflow"), os.getenv("ODOO_CONNECTOR_LOGIN", "printflow-connector"), os.environ["ODOO_CONNECTOR_PASSWORD"]
    ok = True

    def check(label, cond, detail=""):
        nonlocal ok
        ok &= bool(cond)
        print(f"  [{'OK' if cond else 'KO'}] {label}{(' — ' + detail) if detail else ''}")

    def advise(label, cond, detail=""):
        """Ne fait pas échouer la vérification : à compléter avant d'émettre de vraies factures."""
        print(f"  [{'OK' if cond else 'À FAIRE'}] {label}{(' — ' + detail) if detail else ''}")

    uid = rpc(url, "common", "authenticate", db, login, pwd, {})
    check("authentification utilisateur technique", uid, f"uid={uid}")
    call = lambda model, method, *a, **kw: rpc(url, "object", "execute_kw", db, uid, pwd, model, method, list(a), kw)

    comp = call("res.users", "read", [uid], fields=["company_id"])[0]["company_id"]
    c = call("res.company", "read", [comp[0]], fields=["name", "country_id", "currency_id", "account_sale_tax_id"])[0]
    check("société au Maroc", c["country_id"] and c["country_id"][1] in ("Morocco", "Maroc"), c["country_id"][1])
    check("devise MAD", c["currency_id"][1] == "MAD")
    tax = call("account.tax", "read", [c["account_sale_tax_id"][0]], fields=["amount", "type_tax_use"])[0]
    check("TVA vente par défaut 20 %", tax["amount"] == 20.0 and tax["type_tax_use"] == "sale")

    # Délai de paiement par défaut du connecteur : une condition « 100 % à N jours » doit exister dans Odoo.
    days = int(os.getenv("ODOO_PAYMENT_TERM_DAYS", "30"))
    terms = call("account.payment.term.line", "search_read", [["value", "=", "percent"], ["value_amount", "=", 100],
                 ["delay_type", "=", "days_after"], ["nb_days", "=", days]], fields=["payment_id"])
    check(f"condition de paiement « {days} jours » disponible (ODOO_PAYMENT_TERM_DAYS)", terms,
          terms[0]["payment_id"][1] if terms else "à créer dans Facturation > Configuration > Conditions de paiement")

    # Documents : logo et mise en page posés par l'init ; mentions légales à fournir (ODOO_COMPANY_* ou saisie dans Odoo).
    d = call("res.company", "read", [comp[0]], fields=["logo", "external_report_layout_id", "street", "company_registry", "report_footer"])[0]
    check("documents : logo et mise en page", d["logo"] and d["external_report_layout_id"])
    footer = d["report_footer"] or ""
    missing = [k for k, v in (("adresse", d["street"]), ("ICE", d["company_registry"]),
                              ("IF", " IF " in footer), ("RC", "RC " in footer)) if not v]
    advise("mentions légales sur les factures (adresse, ICE, IF, RC)", not missing,
           "manque : " + ", ".join(missing) + " (ODOO_COMPANY_* dans .env, puis relancer odoo-init)" if missing else "")

    mods = {m["name"]: m["state"] for m in call("ir.module.module", "search_read", [["name", "in", ALLOWED + FORBIDDEN]], fields=["name", "state"])}
    for m in ALLOWED:
        check(f"module autorisé installé : {m}", mods.get(m) == "installed")
    bad = [m for m in FORBIDDEN if mods.get(m) == "installed"]
    check("aucun module interdit (mrp, stock, sale, …)", not bad, ", ".join(bad) or "aucun")

    # Inscription libre fermée : la page de connexion ne doit plus proposer « Don't have an account? ».
    login_page = urllib.request.urlopen(url + "/web/login", timeout=30).read().decode("utf-8", "replace")
    check("inscription libre désactivée (page de connexion)", "/web/signup" not in login_page)

    # Français réellement chargé (pas seulement activé) : le menu racine de la comptabilité doit être traduit.
    me = call("res.users", "read", [uid], fields=["lang", "tz"])[0]
    check("connecteur en français, fuseau Maroc", me["lang"] == "fr_FR" and me["tz"] == "Africa/Casablanca", f"{me['lang']} / {me['tz']}")
    menu = call("ir.ui.menu", "search_read", [["parent_id", "=", False], ["name", "in", ["Facturation", "Comptabilité"]]],
                fields=["name"], context={"lang": "fr_FR"})
    check("traductions françaises chargées", menu, menu[0]["name"] if menu else "menu comptable non traduit")

    # Droits : le connecteur doit pouvoir créer contact, produit et facture brouillon. Tout est supprimé ensuite.
    pid = prod = inv = None
    try:
        pid = call("res.partner", "create", {"name": "[VERIFY] Client test", "ref": "VERIFY-CLIENT"})
        prod = call("product.product", "create", {"name": "[VERIFY] Produit test", "default_code": "VERIFY-SKU", "list_price": 10})
        inv = call("account.move", "create", {"move_type": "out_invoice", "partner_id": pid, "ref": "VERIFY-ORDER",
                                              "invoice_line_ids": [(0, 0, {"product_id": prod, "quantity": 2, "price_unit": 10})]})
        m = call("account.move", "read", [inv], fields=["amount_untaxed", "amount_tax", "amount_total", "state"])[0]
        check("droits : contact + produit + facture brouillon", m["state"] == "draft",
              f"HT={m['amount_untaxed']} TVA={m['amount_tax']} TTC={m['amount_total']}")
        check("TVA appliquée automatiquement (2 × 10 = 20 HT → 4 de TVA)", abs(m["amount_tax"] - 4.0) < 0.01)
    except Exception as e:  # noqa: BLE001
        check("droits : contact + produit + facture brouillon", False, str(e)[:160])
    finally:
        for model, rid in (("account.move", inv), ("product.product", prod), ("res.partner", pid)):
            if rid:
                try:
                    call(model, "unlink", [rid])
                except Exception as e:  # noqa: BLE001
                    print(f"  (nettoyage {model} {rid} impossible : {str(e)[:100]})")

    print("RÉSULTAT :", "TOUT EST OK" if ok else "ÉCHEC")
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
