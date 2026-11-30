# API and MQTT contracts
The authoritative contract is the live OpenAPI of each service (`/v3/api-docs`, Swagger UI `/swagger-ui.html`; through the gateway `/docs/<service>`).
Every resource has CRUD under `/api/<resource>` with `page,size,search`. Extra endpoints:
- orders: `GET /api/orders/mine`, `/stats`, `POST /{id}/confirm`, `/{id}/retry-production`, `/{id}/transition`
- quotes: `POST /{id}/send|accept|reject`
- artwork-versions: `POST /{id}/approve|reject`
- production-orders: `/late`, `/stats`, `PUT /{id}/requirements`, `POST /{id}/release|start|pause|resume|cancel`
- production-operations: `/mine`, `PUT /{id}/assignment`, `POST /{id}/start|complete`
- inventory: stocks, stock-movements, reservations, stock alerts
- iot-quality: `POST /api/telemetry`, `GET /api/machines/{id}/telemetry/latest`, `/api/quality-inspections`, `/api/quality/kpis`, `/api/maintenance-orders`, `/api/machine-events`

## MQTT
Broker mosquitto:1883. Topics: `printflow/machines/{machineCode}/telemetry`, `.../status`, `.../events`.
Telemetry payload (JSON): `{"machineCode":"DTF-01","recordedAt":"2026-01-01T10:00:00Z","status":"RUNNING","temperature":62.5,"counter":1200,"speed":0.8,"cycleTimeSeconds":41}`.
Check the exact field names against `iot-simulator/simulator.py` and `TelemetryIngestService`, which are tested together.
