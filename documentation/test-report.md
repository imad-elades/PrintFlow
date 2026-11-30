# Test report (summary, see TEST_REPORT.md for v3.1 details)
Run with `mvn -B test` per module (H2 in PostgreSQL mode, Flyway migrations, mocked JWTs), plus simulator tests and the Angular type-check/build.
| Module | Tests | Result |
|---|---|---|
| customer-service | 11 | pass |
| catalog-service | 5 | pass |
| order-service | 11 | pass |
| production-service | 8 | pass |
| inventory-service | 6 | pass |
| iot-quality-service | 9 | pass |
| gateway | 5 | pass |
| assistant-service (v3) | 40 | pass |
| scripts/business_rules_test.py (live stack) | 103 | pass |
| scripts/assistant_e2e.py (live, fake LLM) | 31 | pass |
| iot-simulator (unittest) | 3 | pass |
| frontend/web | `ng build` development + production compile | pass |

## NOT verified (no Docker, no browser, 1 GB RAM in the build environment)
- `docker compose` stack start, Keycloak realm import and real login (PKCE) flow
- Real PostgreSQL (tests use H2 in PostgreSQL mode) and real Mosquitto broker
- scripts/e2e_scenario.py and scripts/seed_demo.py (syntax-checked only, never run against a live stack)
- Angular app at runtime (compiles, no browser test), field names on list pages were written against the DTOs but not exercised
- Expo mobile app: code only, no `tsc`, no device run
- Service-to-service REST calls are tested with mocked clients, not between running services
Expect small integration fixes on first real run.
