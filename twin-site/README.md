# PrintFlow Twin Site (workshop digital twin, standalone website)

Own website for the workshop: change machine values (status, temperature, speed, counter, ink, pressure, vibration...),
inject faults (overheat, stop, low ink, vibration) and run an automatic simulation. Every value is pushed to PrintFlow
(POST /api/telemetry through the gateway), so Atelier live, the 3D twin, alarms/KPIs and the mobile app show it within seconds.
The page also shows "Vu dans PrintFlow" = the latest telemetry the app itself stored (proof of the link).

Atelier view: http://localhost:8100/workshop (OF, stock, KPIs read from the app; scenarios play through the app API).

Run locally:  PF_GATEWAY=http://localhost:8087 PF_KEYCLOAK=http://localhost:9080 PF_USER=<maintenance/admin user> PF_PASSWORD=... python3 server.py
Deploy: `docker build -t printflow-twin twin-site && docker run -p 8100:8100 -e PF_GATEWAY=https://<your gateway> -e PF_KEYCLOAK=https://<your keycloak> -e PF_USER=... -e PF_PASSWORD=... -e TWIN_ADMIN_KEY=<secret> printflow-twin`
Env: PORT, PF_REALM, PF_CLIENT (needs direct access grants), PF_APP_URL (link shown in header), TWIN_INTERVAL (s), TWIN_ADMIN_KEY (if set, all writes need header X-Twin-Key).
The account used needs ROLE_ADMIN or ROLE_MAINTENANCE (telemetry ingestion). Machines must already exist in PrintFlow.
Limits: values are simulated, no real sensors. The gateway must be reachable over HTTPS from where the site runs.

Sécurité: avec PF_PASSWORD défini, le serveur refuse de démarrer sans TWIN_ADMIN_KEY (sauf TWIN_ALLOW_OPEN=1, démo locale seulement).
