#!/usr/bin/env bash
# Init + start a throwaway PostgreSQL cluster for the sandbox, then create one DB+user per service.
# Usage: ops/pg_setup.sh [/tmp/pgdata]   (wipes and re-inits the cluster directory every run)
set -euo pipefail
cd "$(dirname "$0")/.."
set -a; . ops/dev.env; set +a
DATA="${1:-/tmp/pgdata}"
BIN=/tmp/pg14/usr/lib/postgresql/14/bin
pkill -f "postgres.*$DATA" 2>/dev/null || true; sleep 1
rm -rf "$DATA"; mkdir -p "$DATA"
echo "$POSTGRES_ADMIN_PASSWORD" > /tmp/.pgpw
"$BIN/initdb" -D "$DATA" -U printflow_admin --pwfile=/tmp/.pgpw -E UTF8 >/dev/null
rm -f /tmp/.pgpw
"$BIN/pg_ctl" -D "$DATA" -l /tmp/pg.log -o "-p 5432 -k /tmp -c listen_addresses=localhost" start
export PGPASSWORD="$POSTGRES_ADMIN_PASSWORD"
create() { # db user pass
  psql -h localhost -p 5432 -U printflow_admin -d postgres -v ON_ERROR_STOP=1 <<SQL
CREATE USER $2 WITH PASSWORD '$3';
CREATE DATABASE $1 OWNER $2;
REVOKE ALL ON DATABASE $1 FROM PUBLIC;
GRANT ALL PRIVILEGES ON DATABASE $1 TO $2;
SQL
}
create printflow_customer   printflow_customer   "$CUSTOMER_DB_PASSWORD"
create printflow_catalog    printflow_catalog    "$CATALOG_DB_PASSWORD"
create printflow_order      printflow_order      "$ORDER_DB_PASSWORD"
create printflow_production printflow_production "$PRODUCTION_DB_PASSWORD"
create printflow_inventory  printflow_inventory  "$INVENTORY_DB_PASSWORD"
create printflow_iotquality printflow_iotquality "$IOTQUALITY_DB_PASSWORD"
create printflow_assistant  printflow_assistant  "$ASSISTANT_DB_PASSWORD"
create printflow_notification  printflow_notification  "$NOTIFICATION_DB_PASSWORD"
create printflow_communication printflow_communication "$COMMUNICATION_DB_PASSWORD"
create printflow_payment    printflow_payment    "$PAYMENT_DB_PASSWORD"
echo "postgres ready on :5432 with 10 service databases"
