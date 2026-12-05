#!/usr/bin/env python3
"""Creates (idempotently) the Keycloak client 'printflow-services' used for service-to-service calls (client credentials).

Why a script and not the realm import: Keycloak 26.0.x fails to import a realm file that contains a service-account client
("Session not bound to a realm"), so this client is created through the Admin REST API right after the realm exists.
Env: KEYCLOAK_URL (default http://localhost:9080), KC_ADMIN, KC_ADMIN_PASSWORD, SERVICE_CLIENT_SECRET.
Tokens of this client carry ROLE_SERVICE (hardcoded-role mapper) and the printflow-api audience.
"""
import json, os, sys, time, urllib.error, urllib.parse, urllib.request

KC = os.getenv("KEYCLOAK_URL", "http://localhost:9080")
REALM = "PRINTFLOW"


def call(method, path, body=None, token=None, form=False):
    h = {}
    data = None
    if body is not None:
        data = urllib.parse.urlencode(body).encode() if form else json.dumps(body).encode()
        h["Content-Type"] = "application/x-www-form-urlencoded" if form else "application/json"
    if token:
        h["Authorization"] = "Bearer " + token
    try:
        with urllib.request.urlopen(urllib.request.Request(KC + path, data=data, method=method, headers=h), timeout=20) as r:
            raw = r.read()
            return r.status, (json.loads(raw) if raw and r.headers.get("Content-Type", "").startswith("application/json") else raw)
    except urllib.error.HTTPError as e:
        return e.code, e.read()


def main():
    admin = os.getenv("KC_ADMIN") or sys.exit("KC_ADMIN required")
    pwd = os.getenv("KC_ADMIN_PASSWORD") or sys.exit("KC_ADMIN_PASSWORD required")
    secret = os.getenv("SERVICE_CLIENT_SECRET") or sys.exit("SERVICE_CLIENT_SECRET required")
    for _ in range(60):   # wait for Keycloak
        try:
            if urllib.request.urlopen(KC + f"/realms/{REALM}", timeout=3).status == 200:
                break
        except Exception:
            time.sleep(3)
    s, t = call("POST", "/realms/master/protocol/openid-connect/token",
                {"grant_type": "password", "client_id": "admin-cli", "username": admin, "password": pwd}, form=True)
    assert s == 200, f"admin login failed: {s} {t!r}"
    tok = t["access_token"]
    s, existing = call("GET", f"/admin/realms/{REALM}/clients?clientId=printflow-services", token=tok)
    client = {
        "clientId": "printflow-services", "name": "PrintFlow internal services", "enabled": True, "publicClient": False,
        "secret": secret, "serviceAccountsEnabled": True, "standardFlowEnabled": False, "directAccessGrantsEnabled": False,
        "protocol": "openid-connect", "defaultClientScopes": ["roles", "profile", "email", "printflow-api"],
        "protocolMappers": [{"name": "service-role", "protocol": "openid-connect", "protocolMapper": "oidc-hardcoded-role-mapper",
                             "consentRequired": False, "config": {"role": "ROLE_SERVICE"}}],
    }
    if existing:
        s, _ = call("PUT", f"/admin/realms/{REALM}/clients/{existing[0]['id']}", {**client, "id": existing[0]["id"]}, token=tok)
        print("printflow-services updated" if s in (200, 204) else f"update failed {s}")
    else:
        s, b = call("POST", f"/admin/realms/{REALM}/clients", client, token=tok)
        assert s == 201, f"create failed {s} {b!r}"
        print("printflow-services created")
    grant_user_admin(tok)
    sync_mobile_client(tok)


def mobile_direct_access_enabled(env=None):
    """Direct access grants on printflow-mobile are restricted to demo/dev profiles; prod stays PKCE-only."""
    e = os.environ if env is None else env
    flag = (e.get("MOBILE_DIRECT_ACCESS_GRANTS") or "").strip().lower()
    if flag in {"false", "0", "no"}:
        return False
    if flag in {"true", "1", "yes"}:
        return True
    profile = (e.get("PRINTFLOW_PROFILE") or "prod").strip().lower()
    return profile in {"demo", "dev"}


def sync_mobile_client(tok):
    enabled = mobile_direct_access_enabled()
    s, clients = call("GET", f"/admin/realms/{REALM}/clients?clientId=printflow-mobile", token=tok)
    if s != 200 or not clients:
        return
    c = dict(clients[0])
    c["standardFlowEnabled"] = True
    if bool(c.get("directAccessGrantsEnabled")) != enabled:
        c["directAccessGrantsEnabled"] = enabled
        s, _ = call("PUT", f"/admin/realms/{REALM}/clients/{c['id']}", c, token=tok)
        print(f"printflow-mobile directAccessGrantsEnabled={enabled}" if s in (200, 204) else f"mobile update failed {s}")


def grant_user_admin(tok):
    """Lets the service account call the Admin API for the admin user-management screen (view/query/manage users)."""
    s, cl = call("GET", f"/admin/realms/{REALM}/clients?clientId=printflow-services", token=tok)
    s, sa = call("GET", f"/admin/realms/{REALM}/clients/{cl[0]['id']}/service-account-user", token=tok)
    s, rm = call("GET", f"/admin/realms/{REALM}/clients?clientId=realm-management", token=tok)
    rid = rm[0]["id"]
    wanted = {"view-users", "query-users", "manage-users", "view-realm"}
    s, roles = call("GET", f"/admin/realms/{REALM}/clients/{rid}/roles", token=tok)
    pick = [{"id": r["id"], "name": r["name"]} for r in roles if r["name"] in wanted]
    s, _ = call("POST", f"/admin/realms/{REALM}/users/{sa['id']}/role-mappings/clients/{rid}", pick, token=tok)
    print("realm-management roles granted" if s in (200, 204) else f"grant failed {s}")


if __name__ == "__main__":
    main()
