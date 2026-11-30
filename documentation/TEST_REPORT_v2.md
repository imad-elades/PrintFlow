# PrintFlow v2: test report (what was and was not verified)

Environment of the run: Linux sandbox, 2 GB RAM, **no Docker**. Real components were started by hand: PostgreSQL 16.4, Keycloak 26.0.5 (real realm import), an MQTT broker (amqtt), the 6 Spring Boot services + gateway (JDK 21), Angular production build, headless Chrome.

## Verified for real
| Area | How | Result |
|---|---|---|
| Unit/integration tests of 6 services + gateway | `mvn package` per module (H2 for tests) | pass |
| Keycloak realm import + tokens | real Keycloak 26.0.5, 10 demo users | roles in `realm_access.roles`, audience `printflow-api`, 900 s lifetime |
| Service-account client | `scripts/keycloak_service_client.py` against the Admin API | token has `ROLE_SERVICE` |
| Security (AC03/AC04) | real tokens through the gateway | no token 401, operator on customers/materials 403 |
| Full business scenario | `scripts/e2e_scenario.py` (27 steps) via gateway on real PostgreSQL: customer, product, artwork approval, quote, order, production order, stock reservation, operations by assigned operator, telemetry, quality, shipped, delivered, stock consumed, KPIs | ALL STEPS PASSED (run twice, last on the final build) |
| Resilience: service down | `scripts/resilience_test.py`: production-service killed while an order is confirmed | confirm returns 200, outbox links the production order after restart in ~15-18 s, exactly one production order |
| Gateway with a service down | calls to a stopped service | clean 503 JSON with Retry-After (was a 500 stack trace) |
| Frontend build | `ng build --configuration production` | OK, `npm ci` OK |
| Frontend at runtime | headless Chrome with a real Keycloak access token, real API data | dashboard, stocks, movements, machines screens render (see screenshots) |

## Defects found by actually running it (all fixed)
1. Realm JSON had no built-in client scopes: tokens had no roles, every call would have been 403.
2. Keycloak 26 import crashes on a service-account client in the realm file.
3. Frontend `package-lock.json` out of sync: `npm ci` (Docker build) would fail.
4. Angular list pages rendered "no data" (template `track a ?? b` compile bug).
5. Paging total read the wrong JSON field after the page shape change.
6. Outbox background calls relayed the end user's token (403 on stock consume); they now use the service account.
7. Gateway returned 500 + stack trace when a service was down.

## Resilience features (implemented)
Circuit breaker + retry with backoff + timeouts on service calls, transactional outbox with retry/dead state, idempotent stock reserve/release/consume and order transitions, optimistic locking (409), gateway breaker/retry/rate limit (429)/secure headers, correlation ids in logs and responses, graceful shutdown, health probes, Prometheus metrics.

## NOT verified (be careful)
- **docker-compose, the Dockerfiles and the `keycloak-init` container were never run** (no Docker here). The compose file only parses as YAML.
- **The interactive Keycloak browser login (redirect/PKCE) was not verified**: in headless Chrome the redirect page hung the renderer in this sandbox. The UI was checked with a real token injected into the session instead.
- Gateway was tested on port 8087 (the sandbox occupies 8080).
- Not every screen was opened in the browser (dashboard, stocks, movements, machines were).
- The mobile app (Expo) was not built or run.
- The IoT simulator against the real broker, seed_demo.py, load/performance tests and Prometheus scraping were not run end to end.
- Services ran with tiny heaps (110 MB) because of the sandbox; production sizing untested.

## Addendum (final build, 30 Nov)
Verified live (real Keycloak tokens, real Postgres/MQTT, JDK21 services, headless Chrome; every screenshot inspected and showing content):
- Dashboard with KPI cards, pipeline, workshop, quality (formatted rates) and quality Pareto (screenshot-dashboard.png).
- Order wizard in 3 steps (client, items, review): validation error shown on empty step, then a real order created through the gateway (screenshot-wizard-1/3.png). Order detail now shows the item description and computed line total (was blank in v1).
- Ctrl+K command palette: opens, filters, Enter navigates (screenshot-palette.png).
- Orders, machines, quality inspections, telemetry, stocks, movements, live wall (screenshot-*.png).
- IoT backend: watchdog marks silent machines OFFLINE (one event per silence), BACK_ONLINE on next telemetry, OVERHEAT alarm above printflow.iot.max-temperature (default 85, de-duplicated 5 min), retention purge job (cron, default 30 days), metrics counters. Observed live: 6 OFFLINE events, OVERHEAT and BACK_ONLINE after a 99.5 C point. Pareto endpoint /api/quality/pareto checked against 5 inspections.
- Existing service unit/integration tests (H2) still pass in iot-quality-service on this build.
Not verified: retention purge deletion path (job written, not triggered, no unit test); watchdog and palette have no automated tests; screens not re-screenshotted this round: customers, catalogue, quotes, artworks, production detail, maintenance, incidents, my-tasks, mobile viewport. Orders list still shows customer ids rather than names. docker-compose/Dockerfiles/keycloak-init never run (no Docker). Interactive Keycloak browser login not exercised (token injected). Mobile app, load tests, not run. At most 4-5 JVMs could run at once, so no screenshot was taken with all 7 services together.
