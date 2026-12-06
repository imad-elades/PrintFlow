import os
import pathlib
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import test_cleanup as tc


class DemoSeedAndCleanupTest(unittest.TestCase):
    def test_load_dotenv_handles_unquoted_angle_brackets_and_quotes(self):
        with tempfile.TemporaryDirectory() as tmp:
            pathlib.Path(tmp, ".env").write_text(
                '# comment\nSMTP_FROM=PrintFlow <no-reply@printflow.local>\nDEMO_PW="Abcdef123!@#"\n',
                encoding="utf-8",
            )
            with patch.dict(os.environ, {}, clear=True):
                tc.load_dotenv(tmp)
                self.assertEqual(os.environ["SMTP_FROM"], "PrintFlow <no-reply@printflow.local>")
                self.assertEqual(os.environ["DEMO_PW"], "Abcdef123!@#")

    def test_purge_preserving_demo_uses_valid_sql_and_keeps_demo_ids(self):
        executed = []

        def fake_query(db, sql):
            if db == "printflow_order":
                return ["11111111-1111-1111-1111-111111111111"]
            if db == "printflow_production":
                return ["22222222-2222-2222-2222-222222222222"]
            return []

        with patch.object(tc, "query_ids", side_effect=fake_query), patch.object(
            tc, "run_sql", side_effect=lambda db, sql: executed.append((db, sql))
        ):
            tc.purge_preserving_demo()

        sql_by_db = {db: [] for db, _ in executed}
        for db, sql in executed:
            sql_by_db[db].append(sql)
        inv_sql = " ".join(sql_by_db["printflow_inventory"])
        self.assertIn("reference NOT IN ('22222222-2222-2222-2222-222222222222')", inv_sql)
        self.assertNotIn("AND production_order_id IS NULL", inv_sql)
        ord_sql = " ".join(sql_by_db["printflow_order"])
        self.assertIn("notes NOT LIKE '[DEMO]%'", ord_sql)
        cust_sql = " ".join(sql_by_db["printflow_customer"])
        self.assertIn("customer_code <> 'C-DEMO'", cust_sql)


if __name__ == "__main__":
    unittest.main()
