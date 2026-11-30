# Architecture
```
Angular / Expo ──► Gateway :8080 ──► customer :8081 ─ DB customer_db
   (PKCE login        (JWT check,    catalog  :8082 ─ DB catalog_db
    on Keycloak)       routes /api)  order    :8083 ─ DB order_db      ──REST──► customer, catalog, production
                                     production :8084 ─ DB production_db ──REST──► order, inventory
                                     inventory :8085 ─ DB inventory_db
                                     iot-quality :8086 ─ DB iotquality_db ──REST──► production, order
Machines/simulator ──MQTT :1883──► iot-quality-service (collector)
Keycloak :9080 (realm PRINTFLOW) issues JWTs; each service validates them (JWK set + audience printflow-api).
```
Rules: one database per service, no JPA relation across services (RG03, ids only), REST calls forward the caller's bearer token (BearerRelayClient), schema managed by Flyway (`V1`), OpenAPI on `/v3/api-docs`.

## Main flows
1. **Quote to order**: sales creates a quote (lines priced from catalog variants, volume discount) → send → accept → order DRAFT.
2. **Confirm order**: RG01 (customer, lines, positive quantities), RG02 (artwork approved) → CONFIRMED → production-service creates an idempotent production order (IN_PRODUCTION). If it fails, `retry-production` repeats it.
3. **Production**: release reserves stock in inventory-service (RG04, rolled back if one reservation fails) → operations are assigned, started, completed (RG06, RG07, RG09) → consumption.
4. **Quality**: an inspection with PASSED result moves the order to READY (RG08).
5. **IoT**: MQTT telemetry `printflow/machines/{code}/telemetry` (and `/status`, `/events`) → stored, machine status updated, alerts as machine events (RG10). HTTP push also available.

## Data model (main tables)
- customer: customer, contact, address
- catalog: product, product_variant, artwork, artwork_version
- order: quote, quote_line, sales_order, order_item, order_status_history (RG11)
- production: production_order, production_operation, workstation, material_requirement, incident
- inventory: material, stock_movement, stock_reservation
- iotquality: machine, telemetry_record, machine_event, quality_inspection, defect, maintenance_order
