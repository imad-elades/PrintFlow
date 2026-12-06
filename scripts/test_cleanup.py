#!/usr/bin/env python3
"""Purges test-created rows in Postgres without touching [DEMO] demo data or seed reference data."""
import os
import shutil
import subprocess

SEED_PRODUCTS = "'TS-180','HD-320','PL-220','WW-240','CP-100','TB-140','FB-150'"
SEED_MATERIALS = "'TSHIRT-WHT-M','TSHIRT-BLK-L','INK-CMYK-1L','INK-WHITE-1L','FILM-DTF-ROLL','POWDER-1KG','BAG-PACK'"
SEED_MACHINES = "'M-DTF-01','M-DTF-02','M-DRY-01','M-PRESS-01'"
DEMO_ORDERS_SUB = "SELECT id FROM sales_orders WHERE notes LIKE '[DEMO]%'"
TEST_ORDERS_SUB = "SELECT id FROM sales_orders WHERE notes IS NULL OR notes NOT LIKE '[DEMO]%'"


def run_sql(db: str, sql: str) -> None:
    if shutil.which("psql") and os.getenv("POSTGRES_ADMIN_PASSWORD"):
        env = os.environ.copy()
        env["PGPASSWORD"] = os.environ["POSTGRES_ADMIN_PASSWORD"]
        cmd = ["psql", "-h", os.getenv("PGHOST", "localhost"), "-p", os.getenv("POSTGRES_HOST_PORT", "5433"),
               "-U", "printflow_admin", "-d", db, "-v", "ON_ERROR_STOP=1", "-q", "-c", sql]
        subprocess.run(cmd, env=env, check=True)
    else:
        cmd = ["docker", "exec", "printflow-postgres-1", "psql", "-U", "printflow_admin", "-d", db,
               "-v", "ON_ERROR_STOP=1", "-q", "-c", sql]
        subprocess.run(cmd, check=True)


def query_ids(db: str, sql: str) -> list[str]:
    cmd = ["docker", "exec", "printflow-postgres-1", "psql", "-U", "printflow_admin", "-d", db, "-tAc", sql]
    if shutil.which("psql") and os.getenv("POSTGRES_ADMIN_PASSWORD"):
        env = os.environ.copy()
        env["PGPASSWORD"] = os.environ["POSTGRES_ADMIN_PASSWORD"]
        out = subprocess.check_output(
            ["psql", "-h", os.getenv("PGHOST", "localhost"), "-p", os.getenv("POSTGRES_HOST_PORT", "5433"),
             "-U", "printflow_admin", "-d", db, "-tAc", sql], env=env, text=True)
    else:
        out = subprocess.check_output(cmd, text=True)
    return [line.strip() for line in out.splitlines() if line.strip()]


def purge_preserving_demo() -> None:
    demo_order_ids = query_ids("printflow_order", DEMO_ORDERS_SUB)
    demo_in = ",".join(f"'{i}'" for i in demo_order_ids) if demo_order_ids else "'00000000-0000-0000-0000-000000000000'"
    demo_po_ids = query_ids("printflow_production", f"SELECT id FROM production_orders WHERE order_id IN ({demo_in})")
    demo_po_in = ",".join(f"'{i}'" for i in demo_po_ids) if demo_po_ids else "'00000000-0000-0000-0000-000000000000'"

    statements = [
        ("printflow_payment", f"DELETE FROM payments WHERE order_id NOT IN ({demo_in})"),
        ("printflow_order", "DELETE FROM outbox_events"),
        ("printflow_order", "DELETE FROM quote_lines; DELETE FROM quotes"),
        ("printflow_order", f"DELETE FROM order_items WHERE order_id IN ({TEST_ORDERS_SUB})"),
        ("printflow_order", f"DELETE FROM order_status_history WHERE order_id IN ({TEST_ORDERS_SUB})"),
        ("printflow_order", f"DELETE FROM sales_orders WHERE id IN ({TEST_ORDERS_SUB})"),
        ("printflow_production", "DELETE FROM outbox_events"),
        ("printflow_production", f"DELETE FROM incidents WHERE production_order_id NOT IN ({demo_po_in})"),
        ("printflow_production", f"DELETE FROM material_requirements WHERE production_order_id NOT IN ({demo_po_in})"),
        ("printflow_production", f"DELETE FROM production_operations WHERE production_order_id NOT IN ({demo_po_in})"),
        ("printflow_production", f"DELETE FROM production_orders WHERE id NOT IN ({demo_po_in})"),
        ("printflow_inventory", f"DELETE FROM stock_reservations WHERE production_order_id NOT IN ({demo_po_in})"),
        ("printflow_inventory", f"DELETE FROM stock_movements WHERE material_id IN (SELECT id FROM materials WHERE sku NOT IN ({SEED_MATERIALS})) OR (reason IS NOT NULL AND reason <> 'Opening stock' AND (reference IS NULL OR reference NOT IN ({demo_po_in})))"),
        ("printflow_inventory", f"DELETE FROM materials WHERE sku NOT IN ({SEED_MATERIALS})"),
        ("printflow_iotquality", f"DELETE FROM defects WHERE inspection_id IN (SELECT id FROM quality_inspections WHERE production_order_id NOT IN ({demo_po_in}))"),
        ("printflow_iotquality", f"DELETE FROM quality_inspections WHERE production_order_id NOT IN ({demo_po_in})"),
        ("printflow_catalog", "DELETE FROM artwork_versions WHERE artwork_id IN (SELECT id FROM artworks WHERE name <> 'DEMO-ART')"),
        ("printflow_catalog", "DELETE FROM artworks WHERE name <> 'DEMO-ART'"),
        ("printflow_catalog", f"DELETE FROM product_variants WHERE product_id IN (SELECT id FROM products WHERE reference NOT IN ({SEED_PRODUCTS}))"),
        ("printflow_catalog", f"DELETE FROM products WHERE reference NOT IN ({SEED_PRODUCTS})"),
        ("printflow_customer", "DELETE FROM addresses WHERE customer_id IN (SELECT id FROM customers WHERE customer_code <> 'C-DEMO')"),
        ("printflow_customer", "DELETE FROM contacts WHERE customer_id IN (SELECT id FROM customers WHERE customer_code <> 'C-DEMO')"),
        ("printflow_customer", "DELETE FROM customers WHERE customer_code <> 'C-DEMO'"),
        ("printflow_assistant", "TRUNCATE assistant_audit"),
        ("printflow_iotquality", f"DELETE FROM telemetry WHERE machine_id IN (SELECT id FROM machines WHERE code NOT IN ({SEED_MACHINES}))"),
        ("printflow_iotquality", f"DELETE FROM machine_events WHERE machine_id IN (SELECT id FROM machines WHERE code NOT IN ({SEED_MACHINES}))"),
        ("printflow_iotquality", f"DELETE FROM maintenance_orders WHERE machine_id IN (SELECT id FROM machines WHERE code NOT IN ({SEED_MACHINES}))"),
        ("printflow_iotquality", f"DELETE FROM machines WHERE code NOT IN ({SEED_MACHINES})"),
    ]
    for db, sql in statements:
        run_sql(db, sql)
    print(f"Purged test data; [DEMO] ({len(demo_order_ids)} orders, {len(demo_po_ids)} POs) + seed reference data kept.")


def load_dotenv(root: str | None = None) -> None:
    base = root or os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    for rel in (".env", os.path.join("ops", "dev.env")):
        path = os.path.join(base, rel)
        if os.path.isfile(path):
            with open(path, encoding="utf-8") as fh:
                for raw in fh:
                    line = raw.strip()
                    if not line or line.startswith("#") or "=" not in line:
                        continue
                    k, v = line.split("=", 1)
                    k, v = k.strip(), v.strip()
                    if len(v) >= 2 and v[0] == v[-1] and v[0] in ("'", '"'):
                        v = v[1:-1]
                    os.environ.setdefault(k, v)
            break


def register_cleanup() -> None:
    load_dotenv()
    if os.getenv("CLEANUP", "1") == "0":
        return
    import atexit

    def _cleanup() -> None:
        try:
            purge_preserving_demo()
        except Exception as exc:
            print(f"Cleanup skipped: {exc}")

    atexit.register(_cleanup)


if __name__ == "__main__":
    purge_preserving_demo()
