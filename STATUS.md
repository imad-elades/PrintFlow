# PrintFlow v4 - STATUS (wip3 RECOVERY checkpoint)

Date: 2026-11-30 ~17:05 UTC. VERIFIED recovery checkpoint (supersedes the 16:41 RECOVERY one).

## Verified on the restored stack (this exact source tree)
- business_rules_test.py: 103/103 PASS through the gateway
- payment_test.py: 74/74 PASS through the gateway (simulator, COD, bank transfer, YouCan Pay webhook HMAC, PayPal adapter guards, CMI form HASH cross-checked against an independent python implementation, signed callback -> SUCCEEDED -> receipt mail)
- Fixes applied during verification: order-detail unwrap in payment intents ({order:{...},items:[...]}), removed a double-save optimistic-lock bug in the declined-card path, dev.env aligned with test-suite defaults, kc_stub now signs RS256 (Spring expects RSA JWKs), svc.sh JDK21 path + setsid.

## What this checkpoint is
- The full source tree, restored from `printflow-v4-wip2-checkpoint.zip` (14:19 UTC) PLUS everything rebuilt after it.
- wip2 is OLDER than this. wip2 has no payment-service.
- This checkpoint was taken right after the rebuild compiled, BEFORE the test suites were re-run (per Imad's instruction: checkpoint immediately, even before tests pass).

## Rebuilt after wip2 (compiles cleanly: all 9 jars built with JDK 21)
- backend/payment-service: complete (entity, Flyway V1/V2, security incl. /error permitAll, simulator + webhook HMAC, SMTP receipts, COD/bank-transfer staff flows, refunds, /config, /mine, test-email).
- Provider adapters (from official docs research): YouCan Pay (tokenize + yp.js session + HMAC-SHA256 webhook), PayPal (Orders v2 create/capture, OAuth client credentials, EUR conversion since PayPal has no MAD), CMI (est3Dgate hosted form, HMAC-SHA512 hash, ACTION=POSTAUTH callback with amount reconciliation).
- Gateway: /api/payments route + permitAll for webhook/** and callback/** (each provider authenticates by signature).
- Frontend: pay.component (method picker: test card, COD, virement, YouCan Pay yp.js form, PayPal redirect, CMI hosted form) + my-orders PayPal return handling.
- scripts/payment_test.py: 74 checks (was 43 in wip2).
- .env.example: payment provider block; docker-compose.yml + infrastructure/postgres: payment-service + printflow_payment DB (compose NEVER run by me).
- ops/: sandbox run scripts (dev.env, svc.sh, kc_stub.py, mail_sink.py, pg_setup.sh, deploy_frontend.sh).

## NOT yet re-verified after the wipe (next step, in progress)
- business_rules_test.py (was 103/103) and payment_test.py (was 74/74) need a green re-run on this restored stack.
- Screenshot previews 8/9/10 (PayPal, CMI, yp.js) were approved by Imad pre-wipe; screens themselves unchanged.
- Real provider credentials still needed from Imad in .env: YOUCANPAY_PRIVATE_KEY/PUBLIC_KEY, PAYPAL_CLIENT_ID/SECRET, CMI_CLIENT_ID/STORE_KEY (merchant contract), real SMTP.

## wip4-payments (17:36 UTC)
- Added staff /payments screen (list + collect COD / validate or reject transfer / refund) + admin /my-orders graceful message. Frontend rebuilt+deployed; screenshot verified (26 real payments). Item 20 remaining roles: manager, rest of prodmanager, admin assistant-settings.
- 17:40 /payments rewritten as dedicated page (FR labels, date/client/card/receipt cols, filters, SMTP test block); payment view() extended. Screenshot verified.
- 18:50 item 20 complete (all roles audited); assistant dev key added to dev.env; item 26: test product 'Tee' deleted (Mx* products were already gone), 7 real products remain.

## wip7-twin (20:37 UTC) item 22 digital twin
- New microservice backend/digital-twin-service (port 8089, stateless, JWT resource server): GET /api/twin/state, POST /api/twin/simulate. 4 JUnit tests pass. Gateway route + docker-compose service added (compose never run).
- Frontend /twin: three.js 3D plant (lazy chunk), live KPIs, health bars, what-if simulation. Desktop + mobile screenshots inspected.
- Authz probed live: customer/sales 403, operator state 200 / simulate 403, manager simulate 200, anonymous 401.
- ops/seed_telemetry.py pushes deterministic demo telemetry (data is demo, not from real machines). Backlog shows 0: no open production order right now.
- Model is a documented linear estimate, not a validated physical simulation.

## wip8-homes (20:46 UTC) item 21 role home pages
- Dashboard now opens with a role-specific "À faire" block (live counts, link per line) for SALES, PRODUCTION_MANAGER, OPERATOR, WAREHOUSE, QUALITY, MAINTENANCE, MANAGER; admin keeps the full dashboard. Screens verified: sales, quality, operator, warehouse, maintenance, prodmanager (text + 2 screenshots inspected). NOT verified: manager block (payments/machines), sales "visuels à valider" (catalog service was off), admin.
- Many counts are 0 because demo data is thin (e.g. one completed production order); counts are real, not fabricated.
- Deleting the test machine M-BR-6058007 also removed its maintenance orders (cascade).

## Item 25 chatbot (wip9)
- Built-in role-aware helper (no LLM needed): role guidance, RG01-RG12, live figures with caller's token. With a provider configured, CALLER ROLES is added to the system prompt (provider path tested only with fake provider).
- assistant-service: 7+11+5+2+15 tests pass. Browser-verified (screenshots): sales, warehouse, manager.
- Limits: rule texts in English (from knowledge block); free questions need an LLM provider; not verified for every role.
- Chatbot answers now fully French (RG01-RG12 translated, order statuses translated). assistant-service 40 tests pass.

## Item 23 user management (wip11)
- customer-service: /api/admin/users (ADMIN only): list/search, create+invite, change role, enable/disable, reset password mail, resend invitation. Calls Keycloak Admin REST with the printflow-services service account (scripts/keycloak_service_client.py now grants view-users/query-users/manage-users/view-realm). Mails are sent by Keycloak (realm smtpServer from KC_SMTP_* env).
- Verified against ops/kc_stub.py (new Admin API subset + mails into mail_sink): create, duplicate 400, role change, disable, reset mail, self-disable refused, sales 403. Unit tests added (403 for non-admin, validation).
- NOT verified: real Keycloak (cannot run on 2 GB), real SMTP delivery.
- UI: /users screen (French), screenshot inspected.

## Item 24 Keycloak theme (wip12)
- infrastructure/keycloak/themes/printflow: login (CSS, French messages, dark/light via prefers-color-scheme), account (colour tokens on keycloak.v3), email (French verify/reset/invite texts). Mounted in docker-compose; realm JSON sets loginTheme/accountTheme/emailTheme, default locale fr, smtpServer from KC_SMTP_* env.
- Verified: CSS rendered on a hand-made mock of the login markup (light + dark screenshots). NOT verified: inside real Keycloak 26 (not runnable on 2 GB): real DOM classes, register/reset pages, account console, email rendering.

## Twin visual upgrade (wip13)
- /twin 3D: 5 labelled floor zones (Impression, Pressage, Séchage, Finition, Stock), press/printer/dryer shapes, finition table, stock racks, live sensor panel above each machine (code, state, temperature, pieces/h, redrawn every 5 s), pieces moving along impression>pressage>séchage>finition>stock at a speed driven by the number of running machines, status colours, pulsing red ring for ERROR/STOPPED, selection pulse. Pixel ratio capped at 1.5, shared geometry for pieces.
- Verified: desktop screenshot (3 running, 1 idle). NOT verified: mobile, ERROR/STOPPED alert state (no machine in that state in demo data), real GPU performance (software rendering only).

## Item 27 (wip14)
TEST_REPORT.md written at repo root (done / verified / not verified per requirement). Extra verification this session: manager/admin/sales dashboards, twin on mobile, /payments columns and row actions display.

## Re-verification (wip15)
- JUnit: order 11, production 8, inventory 6, iot-quality 9, catalog 5, assistant 40, customer 13, twin 4: all green. payment-service and gateway have no JUnit.
- payment_test 74/74, business_rules_test 103/103, e2e_scenario all passed, resilience OK.
- Bug fixed: deleting a product left orphan variants (ProductController now cascades). Orphan removed.
- Keycloak realm password policy + brute-force settings added (untested in real Keycloak).
- Browser: Encaisser / Virement reçu / Rembourser clicked on throwaway orders: verified.
- Demo data now contains test orders/payments created by the scripts.

- wip16: payment+gateway JUnit, purge_test_data.sh run (clean demo DB), sales visuels verified.

## wip17 (2026-12-01) IoT + digital twin detail upgrade (new builder, restarted from wip16)
- Environment rebuilt from the wip16 zip (JDK 21, Maven wrapper, PostgreSQL 14 from the Ubuntu package, kc stub). All jars rebuilt.
- iot-quality: telemetry now carries optional `metrics` (JSON, Flyway V2 `telemetry.metrics`): ink C/M/Y/K/W %, film remaining m, waste tank %, humidity, pressure bar, dwell time, belt speed, fan rpm, exhaust temp, power kW, energy kWh, vibration mm/s, good/reject counters, runtime h. Names validated (letters/digits, max 24 channels), non-numeric values dropped, message still accepted. New JUnit test (10 tests green).
- iot-simulator: stateful channels per machine type (ink and film drain, waste fills, energy integrates power, refill at <2 %). 5 unit tests green. ops/seed_telemetry.py now uses the simulator model (demo data, one low white ink on M-DTF-02 so the alarm shows).
- digital-twin-service: state adds metrics, 40-point history, OEE (availability x performance x quality), alarms (French; ink <15/<5 %, film <10 m, waste >85 %, press pressure outside 4-6 bar, vibration >7 mm/s, overheat, error/stopped/stale), KPI power kW / avg OEE / alarm count. New POST /api/twin/nesting (nidation: shelf packing of designs on a DTF film roll, rotation, film length, utilisation %, waste, print-time and ink estimates). JUnit: 9 tests green (alarms, OEE, nesting no-overlap / inside film / rotation / length).
- Frontend /twin rebuilt: full-width 3D plant with detailed components (DTF printer: carriage on rails moving, 5 ink tanks with real levels, film roll shrinking, scrolling printed film, HMI screen, tower light; heat press: pneumatic cylinders and rods, platen cycling, heating glow by temperature, pressure dial reading bar, steam; dryer: moving conveyor slats, 3 spinning fans, heating window glow, chimney smoke; tee-shirts flowing blank then printed; click a machine to select and focus), SVG gauges (temperature, speed/pressure/belt/fan rpm, power, vibration, humidity), counters (cycles, good, rejects %, p/h, cycle time, runtime, kWh), ink tanks, film and waste bars, temperature trend, OEE bars, alarm list, nesting tool with film drawn to scale, existing what-if simulation kept.
- Verified in a real browser (Chrome, software GL) through the gateway: admin desktop screenshots of overview, each machine, nesting result. NOT verified: mobile layout of the new page, real GPU performance, operator/manager role views of the new panel, dryer running-state animation (dryer idle in demo data), real MQTT broker path with metrics (only HTTP ingest and unit tests), docker compose.
- Not re-run this run: business_rules_test, payment_test, e2e, resilience (full stack not started: only iot, production, twin, gateway services up on 2 GB).

## wip18 (2026-12-01 ~11:05 UTC) twin polish + full regression (fresh builder, restarted from wip17)
- Twin UI: sensor labels no longer overlap (placed side by side per zone, smaller, alternate height per zone); camera frames the whole plant on desktop; on a 390 px phone the 3D view is taller (72 vh) and zoomed in on the plant centre (drag or machine tabs to move). Dryer shown RUNNING (seed_telemetry now idles the press instead of the dryer): belt, 3 fans, heating window glow and chimney smoke visible in screenshots (desktop + mobile).
- Regression on the full stack started in small batches (2 GB sandbox, 5-7 JVMs at a time): business_rules_test 103/103, payment_test 74/74, e2e_scenario all 29 checks passed, resilience_test OK (production killed during confirm, self-healed ~18 s, exactly 1 production order).
- Bugs found and fixed while doing it: ops/mail_sink.py default port was the string "1025" (crashed when started without a port argument, which made the payment SMTP-test check fail 70/71); scripts/purge_test_data.sh aborted when the assistant DB had no assistant_audit table, so test machines were never purged (now tolerant). Test scripts add machines (M-E2E-*, M-BR-*) that polluted the twin: purge before a demo.
- NOT re-run this session: Maven JUnit suites (no backend code changed since wip17: twin 9, iot-quality 10 green then), assistant e2e. Still NOT verified: real CMI/YouCan Pay/PayPal credentials, real SMTP, real Keycloak + theme, real LLM key, docker compose, real MQTT with metrics, real GPU, load/cache/security scans. Meaning of "nidation" (film nesting) still unconfirmed by the user.
- Twin with more than 2 machines in the same zone: layout overflows (not fixed; demo has 2 DTF).

## wip22 (2026-12-01)
Ajouts : page d'accueil publique, /inscription + POST /api/public/register, thème clair/sombre/système, vidéo de présentation 52 s. Voir l'addendum wip22 de TEST_REPORT.md. Livraison finale (zip + jars) toujours en attente de l'accord de l'utilisateur.

## wip23 (marketing film + landing polish)
- Video remade as a 38.5 s marketing film (HTML motion graphics rendered frame by frame, wipe transitions, original synthesized music, 8 French voice lines, burned captions + VTT). Source in tools/video-marketing/.
- Landing: trust strip, FAQ, contact section (mailto form; contact details are PLACEHOLDERS in public/contact.config.ts, badge "À renseigner"), footer columns, reveal animations, header overflow fixed.
- Not verified: audio listened by a human, real mail sending (mailto only).

## wip30 (Dec 5, audit batch 1) - what was run in the 2 GB sandbox
Verified (executed):
- Link audit: every /api path used by web, mobile, twin-site, tools and scripts matches a controller mapping (script in this audit; only twin-site's own /api/state|set|sim|fault|reload|app-view and a deliberate 404 probe have no controller, as expected).
- Gateway: 16 JUnit tests pass (9 old, 6 BiAccessTest, 1 new metricsAreNotPublic).
- Mobile: tsc clean, Jest 10/10. Web: production build OK (2 warnings: optional chain NG8107, powerbi-client is CommonJS). Python: compileall OK.
- Earlier today on this code: JUnit 123/123 all modules, live twin to web/mobile link, Power BI CSV feeds against the live gateway.
Fixed:
- SECURITY: gateway /actuator/prometheus, /metrics and any other actuator path were anonymous (anyExchange().permitAll()). Now /actuator/** needs ROLE_ADMIN except health and info. Test added.
- SECURITY: twin-site refuses to start with PF_PASSWORD set and no TWIN_ADMIN_KEY (anyone could write telemetry as admin). TWIN_ALLOW_OPEN=1 for local demos.
- Power BI: per-role report access and RLS identity in BiController/BiAccess (compiles, role mapping unit-tested; token flow against real Power BI NOT tested).
NOT verified (needs Antigravity/his machine): APK build and install, real phone, Power BI Desktop reports, real Keycloak (PKCE), hosting, load/performance tests, full live regression (business_rules 103, payment 74, e2e 29, resilience) this session (box too small: 33 OK then 503s from memory), web unit tests (none exist), Docker compose (never run).
See documentation/ANTIGRAVITY_PROMPT.md.

## wip31 (Dec 5, audit batch 2, static only: no JVM fits next to the 7 core services in 2 GB)
Verified (executed):
- Web: 16 new unit tests (vitest, `npm test` in frontend/web): token claims and role matching, corrupt tokens, errorText, bearer interceptor (only /api, never another host), quantity discount and price rounding, garment tables. 16/16 pass. Production build still OK (initial bundle 643 kB).
- documentation/ROLE_ROUTE_MATRIX.md generated from the code: 152 routes. Only 8 have no @PreAuthorize: payment webhook/callback x3 and /api/public/register (anonymous by design, signature or rate limit), /api/bi/* (role check in code), assistant status/chat (any signed-in user; context is fetched with the caller's own token, so their role limits the data).
- npm audit (web): 4 high advisories on @angular/* 18.2.14 (the last 18.x): XSS in i18n, SVG attribute and sanitization bypass cases. Fixed only in a newer major. The code uses none of innerHTML, bypassSecurityTrust, i18n, so the known paths are not reachable today, but upgrade (Angular 20+) is recommended.
- npm audit (mobile): 55 findings (1 critical in `tar`, mostly Expo/Metro build tooling, not shipped in the app). Run `npx expo install --fix` / upgrade the SDK.
Fixed: web AuthService forced requireHttps=false for every issuer; now plain http is accepted only for localhost.
Deferred / not verified: all live suites (see wip30), Maven dependency scan, APK, Power BI, real Keycloak, hosting, load tests, Angular component tests (only pure logic is covered).
