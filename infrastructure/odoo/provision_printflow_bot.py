#!/usr/bin/env python3
"""Crée / met à jour le compte technique PrintFlow du connecteur Odoo (CADRAGE §7 Q3, option a).

Même principe que sync_twin_user() de scripts/keycloak_service_client.py (compte twin-site), sans modifier ce script :
utilisateur dédié, non administrateur, rôle ROLE_SALES (lecture du détail des commandes, des clients et du catalogue).
Le connecteur ne fait que des GET avec ce compte ; tout ce qu'il ferait resterait tracé au nom « odoo-bot ».
Idempotent. Usage (racine du dépôt, Keycloak démarré) : python3 infrastructure/odoo/provision_printflow_bot.py
Variables (.env) : KC_ADMIN, KC_ADMIN_PASSWORD, ODOO_BOT_USER, ODOO_BOT_PASSWORD, KEYCLOAK_URL (défaut http://localhost:9080).
"""
import json, os, re, sys, urllib.error, urllib.parse, urllib.request

REALM = "PRINTFLOW"
BOT_ROLES = ("ROLE_SALES",)


def load_env(path=".env"):
    if os.path.isfile(path):
        for k, v in re.findall(r"^([A-Z_]+)=(.*)$", open(path, encoding="utf-8").read(), re.M):
            os.environ.setdefault(k, v)


def call(base, method, path, body=None, token=None, form=False):
    headers = {"Authorization": f"Bearer {token}"} if token else {}
    data = None
    if body is not None:
        data = urllib.parse.urlencode(body).encode() if form else json.dumps(body).encode()
        headers["Content-Type"] = "application/x-www-form-urlencoded" if form else "application/json"
    req = urllib.request.Request(base + path, data=data, method=method, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            raw = r.read()
            return r.status, (json.loads(raw) if raw else None)
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode("utf-8", "replace")


def main():
    load_env()
    base = os.getenv("KEYCLOAK_URL", "http://localhost:9080")
    user = (os.getenv("ODOO_BOT_USER") or "odoo-bot").strip()
    pw = (os.getenv("ODOO_BOT_PASSWORD") or "").strip()
    if not pw or pw.startswith("change-me"):
        sys.exit("ODOO_BOT_PASSWORD manquant ou non remplacé dans .env")

    s, tok = call(base, "POST", "/realms/master/protocol/openid-connect/token",
                  {"grant_type": "password", "client_id": "admin-cli",
                   "username": os.environ["KC_ADMIN"], "password": os.environ["KC_ADMIN_PASSWORD"]}, form=True)
    if s != 200:
        sys.exit(f"connexion admin Keycloak impossible ({s})")
    tok = tok["access_token"]

    q = f"/admin/realms/{REALM}/users?username={urllib.parse.quote(user)}&exact=true"
    s, found = call(base, "GET", q, token=tok)
    if s != 200:
        sys.exit(f"recherche utilisateur impossible ({s})")
    if found:
        uid = found[0]["id"]
        print(f"  utilisateur '{user}' déjà présent")
    else:
        payload = {"username": user, "email": f"{user}@printflow.local", "firstName": "Odoo", "lastName": "Connector",
                   "enabled": True, "emailVerified": True, "requiredActions": []}
        s, b = call(base, "POST", f"/admin/realms/{REALM}/users", payload, token=tok)
        if s != 201:
            sys.exit(f"création impossible ({s}) {b}")
        uid = call(base, "GET", q, token=tok)[1][0]["id"]
        print(f"  utilisateur '{user}' créé")

    # Le realm interdit de réutiliser les 3 derniers mots de passe : on ne le redéfinit que s'il ne marche pas déjà.
    s, _ = call(base, "POST", f"/realms/{REALM}/protocol/openid-connect/token",
                {"grant_type": "password", "client_id": "printflow-cli", "username": user, "password": pw}, form=True)
    if s == 200:
        print("  mot de passe déjà à jour")
    else:
        s, b = call(base, "PUT", f"/admin/realms/{REALM}/users/{uid}/reset-password",
                    {"type": "password", "value": pw, "temporary": False}, token=tok)
        if s not in (200, 204):
            sys.exit(f"mot de passe refusé ({s}) — politique : 12+ caractères, majuscule, minuscule, chiffre, spécial. {b}")
        print("  mot de passe défini")

    s, roles = call(base, "GET", f"/admin/realms/{REALM}/roles", token=tok)
    want = [{"id": r["id"], "name": r["name"]} for r in roles if r.get("name") in BOT_ROLES]
    s, _ = call(base, "POST", f"/admin/realms/{REALM}/users/{uid}/role-mappings/realm", want, token=tok)
    if s not in (200, 204):
        sys.exit(f"attribution des rôles impossible ({s})")
    print(f"  rôles de '{user}' : {[r['name'] for r in want]}")


if __name__ == "__main__":
    main()
