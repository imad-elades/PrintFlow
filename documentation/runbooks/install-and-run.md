# Runbook
Prerequisites: Docker 24+ with compose v2 (full stack), or JDK 21 + Node 22 for local work.
1. `cp .env.example .env`, set passwords.
2. `docker compose up -d postgres keycloak mosquitto` (wait for Keycloak healthy; it imports the realm).
3. `docker compose --profile apps up -d --build`.
4. Browse http://localhost:8080 and log in with a demo user.
5. Local dev of one service: `cd backend/order-service && ./mvnw spring-boot:run` (needs the DB and Keycloak from step 2).
6. Web dev: `cd frontend/web && npm install && npm start` (proxy to :8080). Production build: `npx ng build --configuration production`, copy `dist/*` to `backend/gateway/src/main/resources/static`.
7. Mobile: `cd mobile && npm install && npx expo start`; set `EXPO_PUBLIC_API_URL` and `EXPO_PUBLIC_KEYCLOAK_URL` to your machine IP on a real device.
Troubleshooting: 401 = token audience/issuer mismatch (check KC_HOSTNAME and the issuer in `config.js`); order stays CONFIRMED without OF = call `retry-production`.
