# PrintFlow v3.3: test report (what was and was not verified)

## v3.3 change: blank page / frozen tab on first open (found with the user's Docker Desktop run)
- Cause: a redirect loop in the Angular router. Without a token, the guard of the home route redirected to `/`, which is guarded by the same rule, forever. The tab's main thread stayed at 100 % CPU, so the browser could never switch to the Keycloak login page (Network tab: the auth request stays 'Pending'). Found by a CPU trace of the page, reproduced here, fixed.
- Fix: the guard no longer redirects when nobody is signed in; a signed-in user without a matching role goes to a new `/no-access` page; the app does not start until a token exists.
- Verified here with real Keycloak 26.0.5 and real Chrome: open the app, redirected to the Keycloak login page, sign in as admin, back in the app as admin (screenshot inspected). Sign in as `customer` (role without access to the home page): the no-access page shows, no freeze. Dashboard blocks other than stock were empty only because most services were stopped in that run.
- Never verified before v3.3: this browser login path. All earlier screenshots used an injected token.

## v3.2 changes (second audit by the user, stack really ran on Windows: 8 jars built, all 8 services UP, business rules 103/103, e2e scenario, resilience test and seed passed on his PC; browser UI and a real LLM were NOT tested by him)
- Fixed: `ASSISTANT_DB_PASSWORD` was not passed to the postgres container, so the first start crashed in init-databases.sh (unbound variable). Fixed in docker-compose.yml.
- Fixed: host port 5432 conflict. The PostgreSQL host port is now `POSTGRES_HOST_PORT` (default 5433).
- Added `extra_hosts host.docker.internal:host-gateway` on assistant-service, and a README section on reaching Ollama / LM Studio (the model server must listen on 0.0.0.0).
- Checked by script: every `${VAR}` in docker-compose.yml is in .env.example and the reverse; every variable used by init-databases.sh is passed to postgres; every service-to-service URL a service reads is set in its compose block. Not run again: compose itself (not available here), but his run on Windows confirms the stack comes up.

## v3.1 changes (after an external audit by the user on Windows; the audit could not start Docker because the network blocked Docker Hub, so it only contains static findings)
- Audit finding 1 (gateway missing ASSISTANT_SERVICE_URL in docker-compose): the line is present in this build (`docker-compose.yml`, gateway environment). Not reproducible here, but compose was never run, so unverified. Finding 2 (assistant-service missing from `scripts/build-all.sh` and `test-all.sh`): confirmed, fixed. Finding 5 (iot-simulator test used a `/` path, fails on Windows): confirmed, fixed, 3/3 pass. Finding 6 (`test-report.md` outdated): updated.
- Finding 3 (SSRF on provider base URL): confirmed, fixed. New `UrlGuard`: always blocks non-http(s), credentials in the URL, link-local and cloud metadata addresses (169.254.x.x), wildcard and multicast addresses, and the names of internal containers (postgres, keycloak, gateway, services...). Loopback, private networks and host.docker.internal (needed for a local Ollama or LM Studio) are allowed only when `ASSISTANT_ALLOW_LOCAL_MODELS=true` (compose default true; set false on a shared server). Checked at save time and again before every call. 5 unit tests, 1 API test, 4 live checks.
- Finding 3b: the gateway route for assistant-service now has a circuit breaker (time limit 70 s for this route, 20 s for the others) and a `/docs/assistant/**` route (live check: 200).
- Finding 4 (default encryption key): fixed. The service refuses to start if `ASSISTANT_SECRET_KEY` is empty, under 16 characters, or a placeholder (live start check: refused with a clear message). `ASSISTANT_ALLOW_INSECURE_KEY=true` is for local development only.
- UI: production detail shows only the actions valid for the current status (none on COMPLETED or CANCELLED), shows material names, no empty columns; mobile navigation is one scrollable row with the logout button reachable, the Ctrl K button is hidden on small screens; command palette restyled. Screenshots in `documentation/screenshots-v3.1/`.
- Re-run after these changes: assistant-service 40 automated tests pass (was 33), business rules 103/103, assistant live end-to-end 31/31.
- Prebuilt jars are shipped separately (`printflow-v3.1-jars.zip`) so no Maven or JDK is needed on the PC.


v3 adds: an admin-configurable AI assistant (new `assistant-service`), a calmer UI, and a much larger business-rule test suite. The v2 report is kept in `TEST_REPORT_v2.md`; everything it lists still applies unless a line below changes it.

Environment: Linux sandbox, 2 GB RAM, **no Docker**. Real PostgreSQL 16, real MQTT broker, JDK 21 services, headless Chrome. For v3 runs, Keycloak was started once to issue real tokens (10 demo users, real roles), then replaced by a small local stand-in that serves the same signing keys, to save RAM. Tokens are therefore real Keycloak tokens, validated by the services (signature, expiry, audience, roles).

## 1. Business rules (RG01 to RG12): `scripts/business_rules_test.py`, 103 checks, 103 pass
Run through the Gateway on real PostgreSQL with real role tokens. Results: `documentation/business_rules_results.json`.
- RG01 confirmed order needs customer, at least one line, positive quantity, specs. RG02 no production launch without approved artwork. RG03 production order references the order by id only.
- RG04 reservations traceable, available stock never negative. RG05 stock movements are history (edit and delete refused, corrections are adjustments). RG06 operation closure needs a quantity. RG07 good plus rejected consistent with completed. RG08 READY only after production closure and validated quality (a FAILED inspection does not make the order READY). RG09 operator limited by role and assignment. RG10 telemetry timestamped and tied to a known machine. RG11 status changes historised with author and date. RG12 role matrix (every role against sensitive endpoints) and a token with an altered signature is refused.
- Order state machine (allowed and forbidden transitions) and input validation (missing fields, oversize, bad enums, SQL-like text, huge page size, errors always JSON with a correlationId).
- Not covered by this suite: the exact wording of the original specification beyond the RG list above (the spec PDFs were lost when the sandbox was wiped; the RG list was re-typed from the earlier read).

### Defects found and fixed in v3
1. A missing required request parameter (for example `GET /api/reservations` without `productionOrderId`), an unknown path, or a wrong HTTP method returned **403** (the error page was caught by the deny-all rule). Now 400, 404 and 405 in all 7 services.
2. Known and left as is: on a POST with an invalid body, the validation error (400) is returned before the role check (403), because Spring validates the body first. No data is changed or exposed. The suite accepts 400 or 403 there and says so.

## 2. AI assistant (`assistant-service`, port 8088)
- Admin screen: provider type (OpenAI-compatible: OpenAI, Mistral, Groq, DeepSeek, OpenRouter, local Ollama / LM Studio / vLLM; Anthropic; Google Gemini), base URL, model name, API key, temperature, max tokens, test button, default provider. Only ROLE_ADMIN can manage providers. Every role can chat.
- API keys are encrypted with AES-256-GCM (master key from env `ASSISTANT_SECRET_KEY`, **you must set a long random value in production**), never returned by the API (only a hint such as ••••4321), never in error messages.
- The assistant reads live data with the caller's own token, so a role only gets data its role may read. Answers must use only that context; the system prompt tells the model to say when it does not know.
- 33 automated tests pass: cipher round trip and tamper detection; each of the 3 provider clients against a local fake server (exact path, headers, body, error mapping, one retry on 429/5xx, timeouts); API tests for RBAC on every role, key never leaked, default provider rules, validation, rate limit (429), provider failure (502).
- 27 live checks pass through the Gateway (`scripts/assistant_e2e.py`, `scripts/fake_llm_server.py`): key stored encrypted in PostgreSQL, key forwarded to the provider as Bearer, role-aware context (sales has no stock or quality data, warehouse has no order statistics, maintenance only quality KPIs), error paths.
- **NOT verified: any real model.** No real API key was available, so quality of answers from OpenAI, Claude, Gemini, Mistral or a local model is untested. The three request formats follow the providers' public API shapes and are tested against a fake only. Test connection with your own key from the admin screen first.
- No streaming yet (the answer arrives in one piece). Conversation history is kept in the browser only; the server stores an audit line (user, provider, time, latency, status), not the question text.

## 3. UI
Restyled to a calm enterprise look (neutral greys, one blue accent, hairline borders, one sans font, no decoration, simple line icon for the brand and empty states). Added empty states, loading skeletons, focus outlines, aria-live on the chat, and name lookup for customers, materials and machines in lists.
Screenshots with real content are in `documentation/screenshots-v3/`: dashboard, orders (customer names), order detail, customers, catalogue, artworks, production list and detail, stocks, movements, live wall, machines, telemetry, quality inspections, maintenance (empty state), incidents (empty state), assistant settings, chat with an answer, and a sales user on a 390 px wide screen (dashboard, orders, chat), plus operator "my tasks" (empty).
### UI not verified or still weak
- v3.1: re-screenshotted with content: new-order wizard (step 1 only; steps 2 and 3 not re-checked visually), command palette, new inspection form (empty form, not submitted), production detail (completed and released), sales on 390 px (orders, wizard).
- Still not re-screenshotted: quote actions, the order list with the status filter used, maintenance and incident rows with data.
- The floating chat button can still sit over the last table row on small screens.
- Quotes list: the "Ouvrir" link was removed because no quote detail page exists.

## 4. Still not verified (same as v2)
docker-compose (now includes assistant-service, untested), Dockerfiles, keycloak-init, interactive Keycloak browser login (screenshots used an injected token), the mobile app, load tests. The 27-step `e2e_scenario.py` was re-run after the v3 changes, but with the stand-in auth server in place (it hands out one saved token per login), so it is not proof of per-role behaviour; per-role behaviour is covered by the business-rule suite above and by the real-Keycloak run in v2.

## v4 milestone M1: customer shop (print on demand)
Added: `/shop` (catalog by category, customizer with live SVG preview: colour, text, font, logo preview, placement, size grid, live price with the volume discount), cart (saved in the browser), `POST /api/orders/mine` (customer orders for himself only; the customer is taken from the token), `/my-orders` with a status bar, categories CAP, TOTE, FABRIC, richer seed catalog (7 products, many colours and sizes).
Verified (sandbox, auth stub issuing a ROLE_CUSTOMER token, NOT real Keycloak this time): order-service/catalog/customer build with their tests; customer creates orders for 3 pieces (30.00 x 3 = 90.00) and 60 pieces (28.50 x 60 = 1710.00, 5% discount); `/orders/mine` lists them; staff endpoint `POST /api/orders` returns 403 for customer; real Chrome: customer lands on /shop, picks a cap, colour, text, quantity, preview shows the text on the cap, order is created, `/my-orders` shows it.
Not verified: Docker build, real Keycloak login as customer with this build, uploaded image storage (the image is only a browser preview; only its file name is saved in the order), payment (M3), mobile layout of the shop, other browsers.
