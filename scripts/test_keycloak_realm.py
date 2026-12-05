import json
import pathlib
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


if __name__ == "__main__":
    unittest.main()
