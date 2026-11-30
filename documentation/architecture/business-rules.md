# Business rules
| Rule | Where |
|---|---|
| RG01 confirmed order needs customer, lines, positive quantity | order-service OrderService.confirm |
| RG02 artwork must be approved before production | order-service confirm (catalog check) |
| RG03 no cross-service JPA relations | design: ids only |
| RG04 traceable reservations, no negative availability | inventory-service reservations, pessimistic lock |
| RG05 history of movements, correction by adjustment | inventory-service StockMovement ADJUSTMENT |
| RG06 operation completion needs a quantity | production-service |
| RG07 good + rejected consistent with completed | production-service |
| RG08 READY only after production closed and quality passed | iot-quality-service inspection → order-service |
| RG09 operator limited to own operations | production-service operations |
| RG10 telemetry timestamped, known machine | iot-quality-service TelemetryIngestService |
| RG11 status changes historised with author/date | order_status_history |
| RG12 roles central in Keycloak, checked in backend | realm JSON + @PreAuthorize |
