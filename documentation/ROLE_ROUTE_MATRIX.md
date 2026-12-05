# Matrice rôle x route (générée depuis les annotations @PreAuthorize)

Source: lecture statique du code (constantes résolues), pas un test d'exécution. La gateway exige un jeton sur /api/** et chaque service refuse tout le reste (denyAll).

| Service | Méthode | Route | Rôles autorisés |
|---|---|---|---|
| assistant-service | GET | /api/assistant/status | AUCUNE ANNOTATION |
| assistant-service | POST | /api/assistant/chat | AUCUNE ANNOTATION |
| assistant-service | GET | /api/assistant/presets | ADMIN |
| assistant-service | GET | /api/assistant/providers | ADMIN |
| assistant-service | POST | /api/assistant/providers | ADMIN |
| assistant-service | PUT | /api/assistant/providers/{id} | ADMIN |
| assistant-service | DELETE | /api/assistant/providers/{id} | ADMIN |
| assistant-service | POST | /api/assistant/providers/{id}/default | ADMIN |
| assistant-service | POST | /api/assistant/providers/{id}/test | ADMIN |
| assistant-service | GET | /api/assistant/audit | ADMIN |
| catalog-service | GET | /api/artworks | ADMIN, CUSTOMER, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| catalog-service | GET | /api/artworks/{id} | ADMIN, CUSTOMER, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| catalog-service | POST | /api/artworks | ADMIN, CUSTOMER, SALES |
| catalog-service | PUT | /api/artworks/{id} | ADMIN, CUSTOMER, SALES |
| catalog-service | DELETE | /api/artworks/{id} | ADMIN |
| catalog-service | POST | /api/artwork-versions/{id}/approve | ADMIN, SALES |
| catalog-service | POST | /api/artwork-versions/{id}/reject | ADMIN, SALES |
| catalog-service | GET | /api/artwork-versions | ADMIN, CUSTOMER, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| catalog-service | GET | /api/artwork-versions/{id} | ADMIN, CUSTOMER, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| catalog-service | POST | /api/artwork-versions | ADMIN, CUSTOMER, SALES |
| catalog-service | PUT | /api/artwork-versions/{id} | ADMIN, CUSTOMER, SALES |
| catalog-service | DELETE | /api/artwork-versions/{id} | ADMIN |
| catalog-service | GET | /api/products | ADMIN, CUSTOMER, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| catalog-service | GET | /api/products/{id} | ADMIN, CUSTOMER, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| catalog-service | POST | /api/products | ADMIN, SALES |
| catalog-service | PUT | /api/products/{id} | ADMIN, SALES |
| catalog-service | GET | /api/product-variants | ADMIN, CUSTOMER, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| catalog-service | GET | /api/product-variants/{id} | ADMIN, CUSTOMER, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| catalog-service | POST | /api/product-variants | ADMIN, SALES |
| catalog-service | PUT | /api/product-variants/{id} | ADMIN, SALES |
| catalog-service | DELETE | /api/product-variants/{id} | ADMIN |
| catalog-service | GET | /api/products/{productId}/variants | tout utilisateur connecté |
| customer-service | GET | /api/addresses | ADMIN, MANAGER, PRODUCTION_MANAGER, SALES |
| customer-service | GET | /api/addresses/{id} | ADMIN, MANAGER, PRODUCTION_MANAGER, SALES |
| customer-service | POST | /api/addresses | ADMIN, SALES |
| customer-service | PUT | /api/addresses/{id} | ADMIN, SALES |
| customer-service | DELETE | /api/addresses/{id} | ADMIN, SALES |
| customer-service | GET | /api/contacts | ADMIN, MANAGER, PRODUCTION_MANAGER, SALES |
| customer-service | GET | /api/contacts/{id} | ADMIN, MANAGER, PRODUCTION_MANAGER, SALES |
| customer-service | POST | /api/contacts | ADMIN, SALES |
| customer-service | PUT | /api/contacts/{id} | ADMIN, SALES |
| customer-service | DELETE | /api/contacts/{id} | ADMIN, SALES |
| customer-service | GET | /api/customers | ADMIN, MANAGER, PRODUCTION_MANAGER, SALES |
| customer-service | GET | /api/customers/{id} | ADMIN, MANAGER, PRODUCTION_MANAGER, SALES |
| customer-service | POST | /api/customers | ADMIN, SALES |
| customer-service | PUT | /api/customers/{id} | ADMIN, SALES |
| customer-service | DELETE | /api/customers/{id} | ADMIN |
| customer-service | GET | /api/customers/me | ADMIN, CUSTOMER |
| customer-service | POST | /api/public/register | AUCUNE ANNOTATION |
| customer-service | GET | /api/admin/users | tout utilisateur connecté |
| customer-service | POST | /api/admin/users | tout utilisateur connecté |
| customer-service | PUT | /api/admin/users/{id}/roles | tout utilisateur connecté |
| customer-service | PUT | /api/admin/users/{id}/enabled | tout utilisateur connecté |
| customer-service | POST | /api/admin/users/{id}/reset-password | tout utilisateur connecté |
| customer-service | POST | /api/admin/users/{id}/resend-activation | tout utilisateur connecté |
| digital-twin-service | POST | /api/twin/nesting | ADMIN, MANAGER, OPERATOR, PRODUCTION_MANAGER |
| digital-twin-service | GET | /api/twin/state | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| digital-twin-service | POST | /api/twin/simulate | ADMIN, MANAGER, PRODUCTION_MANAGER |
| gateway | GET | /api/bi/embed-config | AUCUNE ANNOTATION |
| gateway | GET | /api/bi/embed-token | AUCUNE ANNOTATION |
| inventory-service | POST | /api/stock-movements | ADMIN, WAREHOUSE |
| inventory-service | GET | /api/stock-movements | ADMIN, MANAGER, PRODUCTION_MANAGER, QUALITY, WAREHOUSE |
| inventory-service | GET | /api/stocks | ADMIN, MANAGER, PRODUCTION_MANAGER, QUALITY, WAREHOUSE |
| inventory-service | GET | /api/stock-alerts | ADMIN, MANAGER, PRODUCTION_MANAGER, QUALITY, WAREHOUSE |
| inventory-service | POST | /api/reservations | ADMIN, PRODUCTION_MANAGER, SERVICE, WAREHOUSE |
| inventory-service | GET | /api/reservations | ADMIN, MANAGER, PRODUCTION_MANAGER, QUALITY, WAREHOUSE |
| inventory-service | POST | /api/reservations/{id}/release | ADMIN, PRODUCTION_MANAGER, SERVICE, WAREHOUSE |
| inventory-service | POST | /api/reservations/{id}/consume | ADMIN, PRODUCTION_MANAGER, SERVICE, WAREHOUSE |
| inventory-service | GET | /api/materials | ADMIN, MANAGER, PRODUCTION_MANAGER, QUALITY, WAREHOUSE |
| inventory-service | GET | /api/materials/{id} | ADMIN, MANAGER, PRODUCTION_MANAGER, QUALITY, WAREHOUSE |
| inventory-service | POST | /api/materials | ADMIN, WAREHOUSE |
| inventory-service | PUT | /api/materials/{id} | ADMIN, WAREHOUSE |
| inventory-service | DELETE | /api/materials/{id} | ADMIN |
| iot-quality-service | GET | /api/defects | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| iot-quality-service | GET | /api/defects/{id} | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| iot-quality-service | POST | /api/defects | ADMIN, QUALITY |
| iot-quality-service | PUT | /api/defects/{id} | ADMIN, QUALITY |
| iot-quality-service | DELETE | /api/defects/{id} | ADMIN, QUALITY |
| iot-quality-service | GET | /api/machines | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| iot-quality-service | GET | /api/machines/{id} | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| iot-quality-service | POST | /api/machines | ADMIN, MAINTENANCE |
| iot-quality-service | PUT | /api/machines/{id} | ADMIN, MAINTENANCE |
| iot-quality-service | DELETE | /api/machines/{id} | ADMIN |
| iot-quality-service | POST | /api/quality-inspections | ADMIN, QUALITY |
| iot-quality-service | GET | /api/quality-inspections | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| iot-quality-service | GET | /api/quality-inspections/{id} | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| iot-quality-service | GET | /api/quality/pareto | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| iot-quality-service | GET | /api/quality/kpis | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| iot-quality-service | GET | /api/telemetry | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| iot-quality-service | GET | /api/machines/{id}/telemetry/latest | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| iot-quality-service | POST | /api/telemetry | ADMIN, MAINTENANCE |
| iot-quality-service | POST | /api/maintenance-orders | ADMIN, MAINTENANCE, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| iot-quality-service | GET | /api/maintenance-orders | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| iot-quality-service | POST | /api/maintenance-orders/{id}/status | ADMIN, MAINTENANCE |
| iot-quality-service | GET | /api/machine-events | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| order-service | POST | /api/orders | ADMIN, SALES |
| order-service | GET | /api/orders | ADMIN, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES |
| order-service | GET | /api/orders/stats | ADMIN, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES |
| order-service | POST | /api/orders/mine | CUSTOMER |
| order-service | GET | /api/orders/mine | ADMIN, CUSTOMER |
| order-service | GET | /api/orders/{id} | ADMIN, CUSTOMER, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES |
| order-service | POST | /api/orders/{id}/confirm | ADMIN, SALES |
| order-service | POST | /api/orders/{id}/retry-production | ADMIN, SALES |
| order-service | POST | /api/orders/{id}/transition | tout utilisateur connecté |
| order-service | POST | /api/quotes | ADMIN, SALES |
| order-service | GET | /api/quotes | ADMIN, MANAGER, PRODUCTION_MANAGER, SALES |
| order-service | GET | /api/quotes/{id} | ADMIN, MANAGER, PRODUCTION_MANAGER, SALES |
| order-service | POST | /api/quotes/{id}/send | ADMIN, SALES |
| order-service | POST | /api/quotes/{id}/accept | ADMIN, SALES |
| order-service | POST | /api/quotes/{id}/reject | ADMIN, SALES |
| payment-service | GET | /api/payments/config | tout utilisateur connecté |
| payment-service | POST | /api/payments/intents | ADMIN, CUSTOMER, SALES |
| payment-service | POST | /api/payments/{id}/pay | ADMIN, CUSTOMER, SALES |
| payment-service | POST | /api/payments/{id}/retry | ADMIN, CUSTOMER, SALES |
| payment-service | POST | /api/payments/webhook | AUCUNE ANNOTATION |
| payment-service | GET | /api/payments/{id}/youcanpay-session | ADMIN, CUSTOMER, SALES |
| payment-service | POST | /api/payments/webhook/youcanpay | AUCUNE ANNOTATION |
| payment-service | POST | /api/payments/{id}/paypal-order | ADMIN, CUSTOMER, SALES |
| payment-service | POST | /api/payments/{id}/paypal-capture | ADMIN, CUSTOMER, SALES |
| payment-service | POST | /api/payments/{id}/cmi-session | ADMIN, CUSTOMER, SALES |
| payment-service | POST | /api/payments/callback/cmi | AUCUNE ANNOTATION |
| payment-service | POST | /api/payments/{id}/collect | ADMIN, MANAGER, SALES |
| payment-service | POST | /api/payments/{id}/validate-transfer | ADMIN, MANAGER, SALES |
| payment-service | POST | /api/payments/{id}/reject-transfer | ADMIN, MANAGER, SALES |
| payment-service | POST | /api/payments/{id}/refund | ADMIN, MANAGER, SALES |
| payment-service | GET | /api/payments/mine | tout utilisateur connecté |
| payment-service | GET | /api/payments | ADMIN, MANAGER, SALES |
| payment-service | POST | /api/payments/test-email | ADMIN |
| production-service | POST | /api/incidents | ADMIN, OPERATOR, PRODUCTION_MANAGER |
| production-service | GET | /api/incidents | ADMIN, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY |
| production-service | GET | /api/production-operations | ADMIN, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| production-service | GET | /api/production-operations/mine | ADMIN, OPERATOR, PRODUCTION_MANAGER |
| production-service | GET | /api/production-operations/{id} | ADMIN, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| production-service | PUT | /api/production-operations/{id}/assignment | ADMIN, PRODUCTION_MANAGER |
| production-service | POST | /api/production-operations/{id}/start | ADMIN, OPERATOR, PRODUCTION_MANAGER |
| production-service | POST | /api/production-operations/{id}/complete | ADMIN, OPERATOR, PRODUCTION_MANAGER |
| production-service | POST | /api/production-orders | ADMIN, PRODUCTION_MANAGER, SALES, SERVICE |
| production-service | GET | /api/production-orders | ADMIN, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| production-service | GET | /api/production-orders/late | ADMIN, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| production-service | GET | /api/production-orders/stats | ADMIN, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| production-service | GET | /api/production-orders/{id} | ADMIN, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| production-service | PUT | /api/production-orders/{id}/requirements | ADMIN, PRODUCTION_MANAGER |
| production-service | POST | /api/production-orders/{id}/release | ADMIN, PRODUCTION_MANAGER |
| production-service | POST | /api/production-orders/{id}/start | ADMIN, PRODUCTION_MANAGER |
| production-service | POST | /api/production-orders/{id}/pause | ADMIN, PRODUCTION_MANAGER |
| production-service | POST | /api/production-orders/{id}/resume | ADMIN, PRODUCTION_MANAGER |
| production-service | POST | /api/production-orders/{id}/cancel | ADMIN, PRODUCTION_MANAGER |
| production-service | GET | /api/workstations | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| production-service | GET | /api/workstations/{id} | ADMIN, MAINTENANCE, MANAGER, OPERATOR, PRODUCTION_MANAGER, QUALITY, SALES, WAREHOUSE |
| production-service | POST | /api/workstations | ADMIN, PRODUCTION_MANAGER |
| production-service | PUT | /api/workstations/{id} | ADMIN, PRODUCTION_MANAGER |
| production-service | DELETE | /api/workstations/{id} | ADMIN |

## Routes sans @PreAuthorize (authentification seule)

- assistant-service GET /api/assistant/status
- assistant-service POST /api/assistant/chat
- customer-service POST /api/public/register
- gateway GET /api/bi/embed-config
- gateway GET /api/bi/embed-token
- payment-service POST /api/payments/webhook
- payment-service POST /api/payments/webhook/youcanpay
- payment-service POST /api/payments/callback/cmi
