#!/usr/bin/env python3
"""Local Keycloak stand-in for the sandbox (HS256, stdlib only). NOT for production.
Serves just what Spring resource-server + scripts/dev_tokens.py need:
  POST /realms/PRINTFLOW/protocol/openid-connect/token   (password + client_credentials grants)
  GET  /realms/PRINTFLOW/protocol/openid-connect/certs   (JWKS, oct key)
  GET  /realms/PRINTFLOW/.well-known/openid-configuration
Users/roles mirror infrastructure/keycloak/printflow-realm.json; password for every demo user: Demo-Pass-2026!
Service account: printflow-services / svc-secret-local-1234567890 (ROLE_SERVICE).
"""
import base64, json, subprocess, time
from http.server import BaseHTTPRequestHandler, HTTPServer
from urllib.parse import parse_qs

PORT = 9080
KEY = "/tmp/kc_stub_key.pem"
# RSA signing (RS256) because Spring resource-server expects RSA keys by default; openssl does the signing (stdlib has no RSA).
import os
if not os.path.exists(KEY): subprocess.run(["openssl", "genrsa", "-out", KEY, "2048"], check=True, capture_output=True)
_n_hex = subprocess.run(["openssl", "rsa", "-in", KEY, "-noout", "-modulus"], check=True, capture_output=True, text=True).stdout.strip().split("=")[1]
N_B64 = base64.urlsafe_b64encode(bytes.fromhex(_n_hex)).rstrip(b"=").decode()
ISS = f"http://localhost:{PORT}/realms/PRINTFLOW"
DEMO_PASSWORD = "Demo-Pass-2026!"
USERS = {
    "admin": ["ROLE_ADMIN"], "manager": ["ROLE_MANAGER"], "sales": ["ROLE_SALES"],
    "prodmanager": ["ROLE_PRODUCTION_MANAGER"], "operator1": ["ROLE_OPERATOR"], "operator2": ["ROLE_OPERATOR"],
    "warehouse": ["ROLE_WAREHOUSE"], "quality": ["ROLE_QUALITY"], "maintenance": ["ROLE_MAINTENANCE"],
    "customer": ["ROLE_CUSTOMER"],
}

def b64(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()

def jwt(sub, name, email, roles, client):
    now = int(time.time())
    head = {"alg": "RS256", "typ": "JWT", "kid": "local"}
    payload = {"iss": ISS, "sub": sub, "aud": "printflow-api", "azp": client, "typ": "Bearer", "scope": "openid profile email",
               "iat": now, "exp": now + 3600, "preferred_username": name, "email": email, "realm_access": {"roles": roles}}
    signing = b64(json.dumps(head, separators=(",", ":")).encode()) + "." + b64(json.dumps(payload, separators=(",", ":")).encode())
    sig = subprocess.run(["openssl", "dgst", "-sha256", "-sign", KEY], input=signing.encode(), check=True, capture_output=True).stdout
    return signing + "." + b64(sig)


# ---- minimal Admin REST API (users, realm roles, execute-actions-email) for the admin user-management screen ----
import smtplib, uuid, re as _re
from email.message import EmailMessage
from urllib.parse import urlparse, unquote
ALL_ROLES = ["ROLE_ADMIN","ROLE_MANAGER","ROLE_SALES","ROLE_PRODUCTION_MANAGER","ROLE_OPERATOR","ROLE_WAREHOUSE","ROLE_QUALITY","ROLE_MAINTENANCE","ROLE_CUSTOMER","ROLE_SERVICE"]
DB = {}
for _u, _r in USERS.items():
    DB[f"local-{_u}"] = {"id": f"local-{_u}", "username": _u, "email": f"{_u}@printflow.test", "firstName": _u.capitalize(), "lastName": "Demo", "enabled": True, "emailVerified": True, "_roles": list(_r)}

def admin_call(h, method):
    pr = urlparse(h.path); path = pr.path; q = parse_qs(pr.query)
    m = _re.match(r"^/admin/realms/PRINTFLOW/(.*)$", path)
    if not m: return False
    auth = h.headers.get("Authorization", "")
    try:
        claims = json.loads(base64.urlsafe_b64decode(auth.split(".")[1] + "=="))
    except Exception:
        h._json({"error": "unauthorized"}, 401); return True
    if "ROLE_SERVICE" not in claims.get("realm_access", {}).get("roles", []):
        h._json({"error": "forbidden"}, 403); return True
    if "chunked" in h.headers.get("Transfer-Encoding", "").lower():
        raw = b""
        while True:
            ln = int(h.rfile.readline().strip() or b"0", 16)
            if ln == 0: h.rfile.readline(); break
            raw += h.rfile.read(ln); h.rfile.readline()
    else:
        raw = h.rfile.read(int(h.headers.get("Content-Length", 0) or 0))
    body = json.loads(raw) if raw else None
    seg = [unquote(x) for x in m.group(1).split("/") if x]
    pub = lambda u: {k: v for k, v in u.items() if not k.startswith("_")}
    if seg == ["users"] and method == "GET":
        s = (q.get("search", [""])[0]).lower()
        h._json([pub(u) for u in DB.values() if s in (u["username"] + " " + u["email"] + " " + u["lastName"]).lower()][: int(q.get("max", ["100"])[0])]); return True
    if seg == ["users"] and method == "POST":
        if any(u["username"] == body["username"] or u["email"].lower() == body["email"].lower() for u in DB.values()):
            h._json({"errorMessage": "User exists"}, 409); return True
        uid = str(uuid.uuid4()); DB[uid] = {**{k: body.get(k) for k in ("username","email","firstName","lastName","enabled","emailVerified")}, "id": uid, "_roles": [], "_actions": body.get("requiredActions", [])}
        h.send_response(201); h.send_header("Location", f"http://localhost:{PORT}/admin/realms/PRINTFLOW/users/{uid}"); h.send_header("Content-Length", "0"); h.end_headers(); return True
    if len(seg) == 2 and seg[0] == "roles" and method == "GET":
        h._json({"id": "rid-" + seg[1], "name": seg[1]} if seg[1] in ALL_ROLES else {"error": "nf"}, 200 if seg[1] in ALL_ROLES else 404); return True
    if len(seg) >= 2 and seg[0] == "users":
        u = DB.get(seg[1])
        if u is None: h._json({"error": "User not found"}, 404); return True
        if len(seg) == 2 and method == "DELETE": DB.pop(seg[1], None); h.send_response(204); h.send_header("Content-Length", "0"); h.end_headers(); return True
        if len(seg) == 2 and method == "GET": h._json(pub(u)); return True
        if len(seg) == 2 and method == "PUT":
            for k in ("email","firstName","lastName","enabled"): u[k] = body.get(k, u.get(k))
            h.send_response(204); h.send_header("Content-Length", "0"); h.end_headers(); return True
        if seg[2:] == ["role-mappings", "realm"]:
            if method == "GET": h._json([{"id": "rid-" + r, "name": r} for r in u["_roles"]]); return True
            names = [r["name"] for r in body]
            u["_roles"] = sorted(set(u["_roles"]) | set(names)) if method == "POST" else [r for r in u["_roles"] if r not in names]
            h.send_response(204); h.send_header("Content-Length", "0"); h.end_headers(); return True
        if seg[2] == "execute-actions-email" and method == "PUT":
            msg = EmailMessage(); msg["From"] = "no-reply@printflow.local"; msg["To"] = u["email"]
            acts = ", ".join(body or [])
            msg["Subject"] = "PrintFlow : activez votre compte" if "VERIFY_EMAIL" in (body or []) else "PrintFlow : réinitialisation du mot de passe"
            msg.set_content(f"Bonjour {u['firstName'] or u['username']},\n\nActions demandées : {acts}.\nLien (stub local) : http://localhost:{PORT}/realms/PRINTFLOW/login-actions/action-token?key=stub-{u['id']}\nValable 48 h.\n")
            try:
                with smtplib.SMTP("localhost", 1025, timeout=5) as sm: sm.send_message(msg)
            except Exception:
                h._json({"errorMessage": "smtp failed"}, 500); return True
            h.send_response(204); h.send_header("Content-Length", "0"); h.end_headers(); return True
    h._json({"error": "not found"}, 404); return True

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def _json(self, obj, code=200):
        body = json.dumps(obj).encode()
        self.send_response(code); self.send_header("Content-Type", "application/json"); self.send_header("Content-Length", str(len(body)))
        self.send_header("Access-Control-Allow-Origin", "*"); self.send_header("Access-Control-Allow-Headers", "*"); self.send_header("Access-Control-Allow-Methods", "*")
        self.end_headers()
        self.wfile.write(body)
    def do_GET(self):
        if admin_call(self, 'GET'): return
        if self.path.endswith("/protocol/openid-connect/certs"):
            self._json({"keys": [{"kty": "RSA", "kid": "local", "alg": "RS256", "use": "sig", "n": N_B64, "e": "AQAB"}]})
        elif self.path.endswith("/.well-known/openid-configuration"):
            self._json({"issuer": ISS, "jwks_uri": ISS + "/protocol/openid-connect/certs",
                        "token_endpoint": ISS + "/protocol/openid-connect/token",
                        "authorization_endpoint": ISS + "/protocol/openid-connect/auth",
                        "end_session_endpoint": ISS + "/protocol/openid-connect/logout",
                        "check_session_iframe": ISS + "/protocol/openid-connect/login-status-iframe.html",
                        "grant_types_supported": ["authorization_code", "password", "client_credentials", "refresh_token"],
                        "response_types_supported": ["code"], "subject_types_supported": ["public"],
                        "id_token_signing_alg_values_supported": ["RS256"],
                        "code_challenge_methods_supported": ["S256"]})
        else:
            self._json({"error": "not found"}, 404)
    def do_OPTIONS(self):
        self._json({})
    def do_PUT(self):
        if not admin_call(self, 'PUT'): self._json({'error': 'not found'}, 404)
    def do_DELETE(self):
        if not admin_call(self, 'DELETE'): self._json({'error': 'not found'}, 404)
    def do_POST(self):
        if admin_call(self, 'POST'): return
        if not self.path.endswith("/protocol/openid-connect/token"):
            return self._json({"error": "not found"}, 404)
        form = parse_qs(self.rfile.read(int(self.headers.get("Content-Length", 0))).decode())
        g = lambda k: form.get(k, [""])[0]
        if g("grant_type") == "password" and g("client_id") in ("printflow-cli", "printflow-web", "printflow-mobile"):
            u = g("username")
            if u in USERS and g("password") == DEMO_PASSWORD:
                return self._json({"access_token": jwt(f"local-{u}", u, f"{u}@printflow.test", USERS[u], g("client_id")),
                                   "token_type": "Bearer", "expires_in": 3600})
            return self._json({"error": "invalid_grant"}, 401)
        if g("grant_type") == "client_credentials" and g("client_id") == "printflow-services" and g("client_secret") == "svc-secret-local-1234567890":
            return self._json({"access_token": jwt("local-service", "service-account-printflow-services", "", ["ROLE_SERVICE"], "printflow-services"),
                               "token_type": "Bearer", "expires_in": 3600})
        self._json({"error": "invalid_client"}, 401)

print(f"kc stub on :{PORT}", flush=True)
HTTPServer(("0.0.0.0", PORT), H).serve_forever()
