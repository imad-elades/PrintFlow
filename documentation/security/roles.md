# Security
Keycloak realm PRINTFLOW, clients: printflow-web (PKCE, public), printflow-mobile (PKCE, redirect `printflow://auth`), printflow-cli (dev only, direct grant).
Roles: ROLE_ADMIN, ROLE_MANAGER, ROLE_SALES, ROLE_PRODUCTION_MANAGER, ROLE_OPERATOR, ROLE_WAREHOUSE, ROLE_QUALITY, ROLE_MAINTENANCE, plus ROLE_CUSTOMER (added for the customer portal).
| Role | Main rights |
|---|---|
| ADMIN | everything |
| MANAGER | read everything |
| SALES | customers, catalog, quotes, orders, artwork approval |
| PRODUCTION_MANAGER | production orders, assignments, workstations |
| OPERATOR | own operations (start/complete), incidents |
| WAREHOUSE | materials, stock movements |
| QUALITY | inspections, defects |
| MAINTENANCE | machines, maintenance orders, telemetry push |
| CUSTOMER | own profile `/api/customers/me`, own orders `/api/orders/mine` |
Enforcement: JWT signature + audience on every service, `@PreAuthorize` on every endpoint; the Angular role guard is UX only.
