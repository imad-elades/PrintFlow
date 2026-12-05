import json
import pathlib
import unittest


class KeycloakRealmTest(unittest.TestCase):
    def test_mobile_client_allows_demo_direct_access_and_required_clients_exist(self):
        realm_path = pathlib.Path(__file__).resolve().parents[1] / "infrastructure" / "keycloak" / "printflow-realm.json"
        realm = json.loads(realm_path.read_text(encoding="utf-8"))
        clients = {c["clientId"]: c for c in realm.get("clients", [])}

        self.assertIn("printflow-web", clients)
        self.assertIn("printflow-mobile", clients)
        self.assertTrue(clients["printflow-mobile"].get("directAccessGrantsEnabled"))
        self.assertTrue(clients["printflow-mobile"].get("publicClient"))


if __name__ == "__main__":
    unittest.main()
