#!/bin/bash
# One logical database + one dedicated user per microservice (no shared business database).
# Passwords come from environment variables (see .env.example); nothing is hard-coded.
set -euo pipefail
create() {
  local db="$1" user="$2" pass="$3"
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres <<SQL
CREATE USER ${user} WITH PASSWORD '${pass}';
CREATE DATABASE ${db} OWNER ${user};
REVOKE ALL ON DATABASE ${db} FROM PUBLIC;
GRANT ALL PRIVILEGES ON DATABASE ${db} TO ${user};
SQL
}
create printflow_customer   printflow_customer   "${CUSTOMER_DB_PASSWORD}"
create printflow_catalog    printflow_catalog    "${CATALOG_DB_PASSWORD}"
create printflow_order      printflow_order      "${ORDER_DB_PASSWORD}"
create printflow_production printflow_production "${PRODUCTION_DB_PASSWORD}"
create printflow_inventory  printflow_inventory  "${INVENTORY_DB_PASSWORD}"
create printflow_iotquality printflow_iotquality "${IOTQUALITY_DB_PASSWORD}"
create printflow_assistant printflow_assistant "${ASSISTANT_DB_PASSWORD}"
create printflow_notification printflow_notification "${NOTIFICATION_DB_PASSWORD}"
create printflow_communication printflow_communication "${COMMUNICATION_DB_PASSWORD}"
create printflow_payment    printflow_payment    "${PAYMENT_DB_PASSWORD}"
# Keycloak database
create printflow_keycloak   printflow_keycloak   "${KEYCLOAK_DB_PASSWORD}"
