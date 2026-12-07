import json
import pathlib
import re
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import keycloak_service_client as ksc


class KeycloakRealmTest(unittest.TestCase):
    def test_realm_keeps_prod_pkce_defaults(self):
        realm_path = pathlib.Path(__file__).resolve().parents[1] / "infrastructure" / "keycloak" / "printflow-realm.json"
        realm = json.loads(realm_path.read_text(encoding="utf-8"))
        clients = {c["clientId"]: c for c in realm.get("clients", [])}

        self.assertIn("printflow-web", clients)
        self.assertIn("printflow-mobile", clients)
        mobile = clients["printflow-mobile"]
        self.assertTrue(mobile.get("standardFlowEnabled"))
        self.assertTrue(mobile.get("publicClient"))
        self.assertFalse(mobile.get("directAccessGrantsEnabled"), "prod default must stay PKCE-only")
        self.assertEqual(mobile.get("attributes", {}).get("pkce.code.challenge.method"), "S256")

    def test_mobile_direct_access_profile_matrix(self):
        self.assertFalse(ksc.mobile_direct_access_enabled({}))
        self.assertFalse(ksc.mobile_direct_access_enabled({"PRINTFLOW_PROFILE": "prod"}))
        self.assertFalse(ksc.mobile_direct_access_enabled({"PRINTFLOW_PROFILE": "demo", "MOBILE_DIRECT_ACCESS_GRANTS": "false"}))
        self.assertTrue(ksc.mobile_direct_access_enabled({"PRINTFLOW_PROFILE": "demo"}))
        self.assertTrue(ksc.mobile_direct_access_enabled({"PRINTFLOW_PROFILE": "dev"}))
        self.assertTrue(ksc.mobile_direct_access_enabled({"MOBILE_DIRECT_ACCESS_GRANTS": "true"}))

    def test_realm_enables_verify_email_and_mailpit_smtp_defaults(self):
        realm_path = pathlib.Path(__file__).resolve().parents[1] / "infrastructure" / "keycloak" / "printflow-realm.json"
        realm = json.loads(realm_path.read_text(encoding="utf-8"))
        self.assertTrue(realm.get("verifyEmail"))
        smtp = realm.get("smtpServer", {})
        self.assertEqual(smtp.get("host"), "${KC_SMTP_HOST:mailpit}")
        self.assertEqual(smtp.get("port"), "${KC_SMTP_PORT:1025}")
        self.assertEqual(smtp.get("auth"), "${KC_SMTP_AUTH:false}")
        self.assertEqual(smtp.get("starttls"), "${KC_SMTP_STARTTLS:false}")
        self.assertEqual(smtp.get("ssl"), "${KC_SMTP_SSL:false}")

    def test_smtp_config_from_env_dev_and_prod(self):
        dev = ksc.smtp_config_from_env({})
        self.assertEqual(dev["host"], "mailpit")
        self.assertEqual(dev["port"], "1025")
        self.assertEqual(dev["from"], "no-reply@printflow.local")
        self.assertEqual(dev["fromDisplayName"], "PrintFlow")
        self.assertEqual(dev["auth"], "false")
        self.assertNotIn("user", dev)

        prod = ksc.smtp_config_from_env({
            "SMTP_HOST": "smtp.provider.example",
            "SMTP_PORT": "587",
            "SMTP_FROM": "PrintFlow Atelier <noreply@atelier.example>",
            "SMTP_AUTH": "true",
            "SMTP_STARTTLS": "true",
            "SMTP_USER": "apikey",
            "SMTP_PASSWORD": "demo-placeholder-password",
        })
        self.assertEqual(prod["host"], "smtp.provider.example")
        self.assertEqual(prod["port"], "587")
        self.assertEqual(prod["from"], "noreply@atelier.example")
        self.assertEqual(prod["fromDisplayName"], "PrintFlow Atelier")
        self.assertEqual(prod["auth"], "true")
        self.assertEqual(prod["starttls"], "true")
        self.assertEqual(prod["ssl"], "false")
        self.assertEqual(prod["user"], "apikey")
        self.assertEqual(prod["password"], "demo-placeholder-password")

        gmail = ksc.smtp_config_from_env({
            "SMTP_HOST": "smtp.gmail.com",
            "SMTP_PORT": "587",
            "SMTP_FROM": "PrintFlow <atelier.demo@gmail.com>",
            "SMTP_AUTH": "true",
            "SMTP_STARTTLS": "true",
            "SMTP_USER": "atelier.demo@gmail.com",
            "SMTP_PASSWORD": "app-password-placeholder",
        })
        self.assertEqual(gmail["host"], "smtp.gmail.com")
        self.assertEqual(gmail["port"], "587")
        self.assertEqual(gmail["auth"], "true")
        self.assertEqual(gmail["starttls"], "true")
        self.assertEqual(gmail["ssl"], "false")
        self.assertEqual(gmail["from"], "atelier.demo@gmail.com")
        self.assertEqual(gmail["user"], "atelier.demo@gmail.com")

    def test_email_theme_escapes_apostrophes_for_messageformat(self):
        root = pathlib.Path(__file__).resolve().parents[1] / "infrastructure" / "keycloak" / "themes" / "printflow"
        for rel in ("email/messages/messages_fr.properties", "login/messages/messages_fr.properties"):
            for lineno, line in enumerate((root / rel).read_text(encoding="utf-8").splitlines(), 1):
                if "=" not in line or line.lstrip().startswith("#"):
                    continue
                val = line.split("=", 1)[1]
                if "email" in rel or re.search(r"\{\d+\}", val):
                    cleaned = val.replace("''", "")
                    self.assertNotIn("'", cleaned, f"Unescaped apostrophe breaks MessageFormat in {rel}:{lineno}: {line}")

    def test_twin_user_roles_least_privilege_and_noop_without_password(self):
        self.assertNotIn("ROLE_ADMIN", ksc.TWIN_ROLES)
        for req in ("ROLE_MAINTENANCE", "ROLE_PRODUCTION_MANAGER", "ROLE_WAREHOUSE", "ROLE_QUALITY"):
            self.assertIn(req, ksc.TWIN_ROLES)
        orig_call = ksc.call
        calls = []
        ksc.call = lambda *a, **kw: calls.append(a) or (200, [])
        try:
            ksc.sync_twin_user("tok", {"TWIN_BOT_PASSWORD": ""})
            self.assertEqual(calls, [])
        finally:
            ksc.call = orig_call


if __name__ == "__main__":
    unittest.main()
