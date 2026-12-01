#!/usr/bin/env bash
# Removes everything the test scripts (business_rules/e2e/resilience/payment) and manual tests created,
# keeps the reference data of scripts/seed_demo.py (7 products + variants, C-DEMO, 6 materials with
# opening stock, 4 machines, 5 workstations) and the telemetry of the seeded machines.
# Orders, quotes, payments, production, reservations, inspections and artworks are transactional: all removed.
# Usage: scripts/purge_test_data.sh      (needs ops/dev.env; run with the services stopped or idle)
set -euo pipefail
cd "$(dirname "$0")/.."
set -a; . ops/dev.env; set +a
export PGPASSWORD="$POSTGRES_ADMIN_PASSWORD"
q() { psql -h "${PGHOST:-localhost}" -U printflow_admin -d "$1" -v ON_ERROR_STOP=1 -q -c "$2"; }
SEED_PRODUCTS="'TS-180','HD-320','PL-220','WW-240','CP-100','TB-140','FB-150'"
SEED_MATERIALS="'TSHIRT-WHT-M','TSHIRT-BLK-L','INK-CMYK-1L','FILM-DTF-ROLL','POWDER-1KG','BAG-PACK'"
SEED_MACHINES="'M-DTF-01','M-DTF-02','M-DRY-01','M-PRESS-01'"
q printflow_payment  "TRUNCATE payments CASCADE"
q printflow_order    "TRUNCATE order_items, order_status_history, outbox_events, quote_lines, quotes, sales_orders CASCADE"
q printflow_production "TRUNCATE incidents, material_requirements, production_operations, production_orders, outbox_events CASCADE"
q printflow_inventory "TRUNCATE stock_reservations CASCADE"
q printflow_inventory "DELETE FROM stock_movements WHERE material_id IN (SELECT id FROM materials WHERE sku NOT IN ($SEED_MATERIALS))"
q printflow_inventory "DELETE FROM materials WHERE sku NOT IN ($SEED_MATERIALS)"
q printflow_iotquality "TRUNCATE defects, quality_inspections CASCADE"
q printflow_catalog  "TRUNCATE artwork_versions, artworks CASCADE"
q printflow_catalog  "DELETE FROM product_variants WHERE product_id IN (SELECT id FROM products WHERE reference NOT IN ($SEED_PRODUCTS))"
q printflow_catalog  "DELETE FROM products WHERE reference NOT IN ($SEED_PRODUCTS)"
q printflow_customer "DELETE FROM addresses WHERE customer_id IN (SELECT id FROM customers WHERE customer_code <> 'C-DEMO')" || true
q printflow_customer "DELETE FROM contacts WHERE customer_id IN (SELECT id FROM customers WHERE customer_code <> 'C-DEMO')" || true
q printflow_customer "DELETE FROM customers WHERE customer_code <> 'C-DEMO'"
q printflow_assistant "TRUNCATE assistant_audit" || true
for t in telemetry machine_events maintenance_orders; do
  q printflow_iotquality "DELETE FROM $t WHERE machine_id IN (SELECT id FROM machines WHERE code NOT IN ($SEED_MACHINES))"
done
q printflow_iotquality "DELETE FROM machines WHERE code NOT IN ($SEED_MACHINES)"
echo "Purged test data; seed reference data kept."
