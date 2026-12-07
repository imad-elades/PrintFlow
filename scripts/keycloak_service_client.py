#!/usr/bin/env python3
"""Creates (idempotently) the Keycloak client 'printflow-services' used for service-to-service calls (client credentials).

Why a script and not the realm import: Keycloak 26.0.x fails to import a realm file that contains a service-account client
("Session not bound to a realm"), so this client is created through the Admin REST API right after the realm exists.
Env: KEYCLOAK_URL (default http://localhost:9080), KC_ADMIN, KC_ADMIN_PASSWORD, SERVICE_CLIENT_SECRET.
Tokens of this client carry ROLE_SERVICE (hardcoded-role mapper) and the printflow-api audience.
"""
import email.utils, json, os, sys, time, urllib.error, urllib.parse, urllib.request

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
    sync_realm_smtp(tok)
    sync_twin_user(tok)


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


def smtp_config_from_env(env=None):
    """Builds Keycloak realm smtpServer config from KC_SMTP_* (falling back to SMTP_* then Mailpit defaults)."""
    e = os.environ if env is None else env
    def pick(*keys, default=""):
        for k in keys:
            v = (e.get(k) or "").strip()
            if v:
                return v
        return default
    def flag(*keys):
        return "true" if pick(*keys, default="false").lower() in {"true", "1", "yes"} else "false"
    raw_from = pick("KC_SMTP_FROM", "SMTP_FROM", default="PrintFlow <no-reply@printflow.local>")
    display, addr = email.utils.parseaddr(raw_from)
    cfg = {
        "host": pick("KC_SMTP_HOST", "SMTP_HOST", default="mailpit"),
        "port": pick("KC_SMTP_PORT", "SMTP_PORT", default="1025"),
        "from": addr or "no-reply@printflow.local",
        "fromDisplayName": display or "PrintFlow",
        "auth": flag("KC_SMTP_AUTH", "SMTP_AUTH"),
        "ssl": flag("KC_SMTP_SSL", "SMTP_SSL"),
        "starttls": flag("KC_SMTP_STARTTLS", "SMTP_STARTTLS"),
    }
    user = pick("KC_SMTP_USER", "SMTP_USER")
    pw = e.get("KC_SMTP_PASSWORD") or e.get("SMTP_PASSWORD") or ""
    if cfg["auth"] == "true" and user:
        cfg["user"] = user
        cfg["password"] = pw
    return cfg


def sync_realm_smtp(tok):
    s, realm = call("GET", f"/admin/realms/{REALM}", token=tok)
    if s != 200 or not isinstance(realm, dict):
        print(f"realm fetch failed {s}")
        return
    desired_smtp = smtp_config_from_env()
    if realm.get("verifyEmail") is True and realm.get("smtpServer") == desired_smtp:
        print(f"realm SMTP already synced ({desired_smtp['host']}:{desired_smtp['port']})")
        return
    realm["verifyEmail"] = True
    realm["smtpServer"] = desired_smtp
    s, b = call("PUT", f"/admin/realms/{REALM}", realm, token=tok)
    print(f"realm SMTP synced ({desired_smtp['host']}:{desired_smtp['port']})" if s in (200, 204) else f"realm SMTP update failed {s} {b!r}")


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


TWIN_ROLES = ("ROLE_MAINTENANCE", "ROLE_PRODUCTION_MANAGER", "ROLE_WAREHOUSE", "ROLE_QUALITY")


def sync_twin_user(tok, env=None):
    """Creates/updates the dedicated non-admin twin-site user when TWIN_BOT_PASSWORD is set in env."""
    e = os.environ if env is None else env
    pw = (e.get("TWIN_BOT_PASSWORD") or "").strip()
    if not pw:
        return
    username = (e.get("TWIN_BOT_USER") or "twin-site").strip() or "twin-site"
    s, found = call("GET", f"/admin/realms/{REALM}/users?username={urllib.parse.quote(username)}&exact=true", token=tok)
    if s != 200:
        print(f"twin user lookup failed {s}")
        return
    if found:
        uid = found[0]["id"]
    else:
        payload = {"username": username, "email": f"{username}@printflow.local", "firstName": "Twin", "lastName": "Site",
                   "enabled": True, "emailVerified": True, "requiredActions": []}
        s, b = call("POST", f"/admin/realms/{REALM}/users", payload, token=tok)
        if s != 201:
            print(f"twin user create failed {s} {b!r}")
            return
        _, found = call("GET", f"/admin/realms/{REALM}/users?username={urllib.parse.quote(username)}&exact=true", token=tok)
        uid = found[0]["id"]
    s, _ = call("PUT", f"/admin/realms/{REALM}/users/{uid}/reset-password", {"type": "password", "value": pw, "temporary": False}, token=tok)
    if s not in (200, 204):
        print(f"twin user password failed {s}")
        return
    s, realm_roles = call("GET", f"/admin/realms/{REALM}/roles", token=tok)
    if s == 200 and isinstance(realm_roles, list):
        want = [{"id": r["id"], "name": r["name"]} for r in realm_roles if r.get("name") in TWIN_ROLES]
        if want:
            s, _ = call("POST", f"/admin/realms/{REALM}/users/{uid}/role-mappings/realm", want, token=tok)
            print(f"twin user '{username}' synced with roles {[r['name'] for r in want]}" if s in (200, 204) else f"twin roles failed {s}")


if __name__ == "__main__":
    main()
