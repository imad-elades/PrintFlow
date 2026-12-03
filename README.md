<!-- Improved compatibility of back to top link: See: https://github.com/othneildrew/Best-README-Template/pull/73 -->
<a id="readme-top"></a>

<!-- PROJECT SHIELDS -->
[![Contributors][contributors-shield]][contributors-url]
[![Forks][forks-shield]][forks-url]
[![Stargazers][stars-shield]][stars-url]
[![Issues][issues-shield]][issues-url]
[![LinkedIn][linkedin-shield]][linkedin-url]

<!-- PROJECT HEADER -->
<br />
<div align="center">
  <a href="https://github.com/imad-elades/PrintFlow">
    <img src="frontend/web/src/assets/presentation-poster.jpg" alt="PrintFlow Banner" width="680" />
  </a>

  <h1 align="center">PrintFlow — Industrial Textile Printing ERP, MES &amp; 3D Digital Twin</h1>

  <p align="center">
    Microservices ERP / GPAO / MES platform for on-demand textile printing: e-commerce studio, quotes &amp; orders, artwork approval, workshop execution, stock reservations, IoT/MQTT telemetry, Three.js 3D Digital Twin, AI Assistant, and multi-gateway payments.
    <br />
    <a href="https://github.com/imad-elades/PrintFlow/tree/main/documentation"><strong>Explore the docs »</strong></a>
    <br />
    <br />
    <a href="#demo-video">View Demo Video</a>
    &middot;
    <a href="https://github.com/imad-elades/PrintFlow/issues/new?labels=bug">Report Bug</a>
    &middot;
    <a href="https://github.com/imad-elades/PrintFlow/issues/new?labels=enhancement">Request Feature</a>
  </p>
</div>

<!-- TABLE OF CONTENTS -->
<details>
  <summary>Table of Contents</summary>
  <ol>
    <li>
      <a href="#about-the-project">About The Project</a>
      <ul>
        <li><a href="#demo-video">Demo Video</a></li>
        <li><a href="#built-with">Built With</a></li>
      </ul>
    </li>
    <li><a href="#architecture--services">Architecture &amp; Services</a></li>
    <li>
      <a href="#getting-started">Getting Started</a>
      <ul>
        <li><a href="#prerequisites">Prerequisites</a></li>
        <li><a href="#installation">Installation</a></li>
      </ul>
    </li>
    <li>
      <a href="#usage">Usage</a>
      <ul>
        <li><a href="#demo-accounts">Demo Accounts</a></li>
        <li><a href="#screenshots">Screenshots</a></li>
        <li><a href="#automated-tests">Automated Tests</a></li>
      </ul>
    </li>
    <li><a href="#roadmap">Roadmap</a></li>
    <li><a href="#contributing">Contributing</a></li>
    <li><a href="#license">License</a></li>
    <li><a href="#contact">Contact</a></li>
    <li><a href="#acknowledgments">Acknowledgments</a></li>
  </ol>
</details>

<!-- ABOUT THE PROJECT -->
## About The Project

[![PrintFlow Landing & Shop][product-screenshot]](https://github.com/imad-elades/PrintFlow)

**PrintFlow** is a full-stack industrial digitalization platform designed for on-demand textile printing workshops (DTF, screen printing, heat press, drying, and finishing). Built from the functional and technical specifications (ENSA Béni Mellal), it bridges commercial operations, shop-floor execution, real-time IoT monitoring, and customer self-service:

- **Public Storefront & 3D Garment Studio**: Product showcase, interactive garment customization, self-registration (`POST /api/public/register`), and customer order tracking.
- **Quotes, Orders & Artwork Gate (RG01–RG02)**: Multi-step order wizard with mandatory artwork approval before production launch.
- **Production & Traceable Inventory (RG03–RG09)**: Production order orchestration via Outbox pattern, operator task assignment, non-negative stock reservations, and immutable stock movement ledger.
- **IoT Telemetry & 3D Digital Twin (RG10)**: Real-time Mosquitto MQTT ingestion, Python stateful machine simulator, Three.js 3D plant visualization (`/twin`), live OEE/TRS indicators, alarms, and DTF film nesting (`POST /api/twin/nesting`).
- **Quality & Maintenance**: Quality inspections, Pareto defect analytics, incident reporting, and maintenance work orders.
- **AI Assistant & Multi-Gateway Payments**: Role-aware LLM assistant (`AES-256-GCM` key encryption, SSRF guard, Ollama/OpenAI/Anthropic/Gemini support) and payment workflows (Test Card, COD, Bank Transfer, YouCan Pay, PayPal, CMI).
- **Zero-Trust Security (RG12)**: Keycloak 26 OAuth2/OIDC (PKCE S256) enforced at both the Spring Cloud Gateway and every downstream microservice (`@PreAuthorize`).

<p align="right">(<a href="#readme-top">back to top</a>)</p>

### Demo Video

> Watch the 38-second marketing & platform presentation video (`frontend/web/src/assets/presentation.mp4` · French captions in `presentation.fr.vtt`):

https://github.com/imad-elades/PrintFlow/raw/main/frontend/web/src/assets/presentation.mp4

<div align="center">
  <a href="https://github.com/imad-elades/PrintFlow/raw/main/frontend/web/src/assets/presentation.mp4">
    <img src="frontend/web/src/assets/presentation-poster.jpg" alt="Watch PrintFlow Demo Video" width="680" />
  </a>
  <br />
  <a href="https://github.com/imad-elades/PrintFlow/raw/main/frontend/web/src/assets/presentation.mp4"><strong>▶ Play / Download Demo Video (MP4)</strong></a>
  &middot;
  <a href="frontend/web/src/assets/presentation.fr.vtt">French Subtitles (.vtt)</a>
</div>

<p align="right">(<a href="#readme-top">back to top</a>)</p>

### Built With

* [![Java][Java-badge]][Java-url]
* [![Spring Boot][SpringBoot-badge]][SpringBoot-url]
* [![Angular][Angular-badge]][Angular-url]
* [![Three.js][ThreeJS-badge]][ThreeJS-url]
* [![PostgreSQL][PostgreSQL-badge]][PostgreSQL-url]
* [![Keycloak][Keycloak-badge]][Keycloak-url]
* [![Mosquitto][Mosquitto-badge]][Mosquitto-url]
* [![React Native][Expo-badge]][Expo-url]
* [![Python][Python-badge]][Python-url]
* [![Docker][Docker-badge]][Docker-url]

<p align="right">(<a href="#readme-top">back to top</a>)</p>

<!-- ARCHITECTURE & SERVICES -->
## Architecture & Services

Each microservice owns a dedicated logical PostgreSQL database (database-per-service, no cross-service JPA relations) and communicates via REST with Resilience4j circuit breakers and the Outbox pattern.

| Component | Path | Port | Responsibility |
|---|---|---|---|
| **API Gateway + Web SPA** | `backend/gateway` | `8080` | Routing, rate limiting, Resilience4j, serves Angular 18 build |
| **customer-service** | `backend/customer-service` | `8081` | Customers, contacts, addresses, public signup & Keycloak user admin |
| **catalog-service** | `backend/catalog-service` | `8082` | Products, variants, artworks & approval workflow |
| **order-service** | `backend/order-service` | `8083` | Quotes, orders, state machine, Outbox relay |
| **production-service** | `backend/production-service` | `8084` | Production orders, operations, workstations, incidents |
| **inventory-service** | `backend/inventory-service` | `8085` | Materials, stock levels, reservations, movement history |
| **iot-quality-service** | `backend/iot-quality-service` | `8086` | Machines, MQTT telemetry, inspections, defects, maintenance |
| **assistant-service** | `backend/assistant-service` | `8088` | Role-aware AI assistant, encrypted LLM provider keys |
| **digital-twin-service** | `backend/digital-twin-service` | `8089` | 3D Digital Twin state, OEE, alarms, DTF film nesting |
| **payment-service** | `backend/payment-service` | `8090` | Test Card, COD, Bank Transfer, YouCan Pay, PayPal, CMI, SMTP |
| **Keycloak (PRINTFLOW)** | `infrastructure/keycloak` | `9080` | OAuth2 / OIDC identity provider & custom PrintFlow theme |
| **PostgreSQL 16.4** | `infrastructure/postgres` | `5433` (host) / `5432` | Logical DBs (`printflow_*`) initialized via `init-databases.sh` |
| **Mosquitto MQTT** | `infrastructure/mosquitto` | `1883` | IoT telemetry broker |
| **Web Frontend** | `frontend/web` | — | Angular 18 + Three.js + `angular-oauth2-oidc` (PKCE) |
| **Mobile App** | `mobile` | — | Expo SDK 51 / React Native 0.74 |
| **IoT Simulator** | `iot-simulator` | — | Stateful Python MQTT telemetry generator |

<p align="right">(<a href="#readme-top">back to top</a>)</p>

<!-- GETTING STARTED -->
## Getting Started

Follow these steps to build and run the full PrintFlow stack locally with Docker Compose.

### Prerequisites

- **Docker Desktop** (with Docker Compose v2)
- **JDK 21** (only required if building JARs directly on host; otherwise you can compile using `maven:3.9.9-eclipse-temurin-21` in Docker)
- **Python 3** (for demo seeding and E2E/business-rule verification scripts)

### Installation

1. **Clone the repository**
   ```sh
   git clone https://github.com/imad-elades/PrintFlow.git
   cd PrintFlow
   ```

2. **Create and configure `.env`**
   ```sh
   cp .env.example .env
   ```
   > **Important:** `DEMO_PASSWORD` must comply with the Keycloak realm password policy (at least 12 characters, 1 uppercase, 1 lowercase, 1 digit, 1 special character — avoid `$` and `#` in `.env` for Docker Compose interpolation, e.g. `DemoPass@2026!`). Set `ASSISTANT_SECRET_KEY` to a 32+ character random string.

3. **Build the backend JARs**
   ```sh
   ./scripts/build-all.sh --skip-tests
   ```
   *(Or on Windows without local JDK 21, build via Docker `maven:3.9.9-eclipse-temurin-21` for all 10 services in `backend/*`.)*

4. **Start infrastructure (PostgreSQL, Keycloak, Mosquitto) and wait until healthy**
   ```sh
   docker compose up -d postgres keycloak mosquitto
   ```

5. **Build and start all application services**
   ```sh
   docker compose --profile apps up -d --build
   ```
   *(Optional)* Start the IoT simulator:
   ```sh
   docker compose --profile sim up -d --build
   ```

6. **Seed demo data (optional)**
   ```sh
   DEMO_PASSWORD=DemoPass@2026! python3 scripts/seed_demo.py
   ```

<p align="right">(<a href="#readme-top">back to top</a>)</p>

<!-- USAGE EXAMPLES -->
## Usage

Open **`http://localhost:8080`** in your browser.
- **Public landing & shop**: Accessible immediately (`/` and `/shop`).
- **ERP / MES Portal**: Automatically redirects to Keycloak (`http://localhost:9080`) using Authorization Code + PKCE.
- **Command Palette**: Press `Ctrl+K` anywhere inside the ERP to jump across screens.
- **Swagger / OpenAPI**: `http://localhost:808x/v3/api-docs` (also proxied through the gateway under `/docs/<service>`).

### Demo Accounts

All demo users imported into the `PRINTFLOW` realm share the `DEMO_PASSWORD` set in your `.env`:

| Username | Keycloak Role | Scope |
|---|---|---|
| `admin` | `ROLE_ADMIN` | Full access, User Management, Assistant IA settings |
| `manager` | `ROLE_MANAGER` | Executive KPIs, Digital Twin simulation, oversight |
| `sales` | `ROLE_SALES` | Customers, Catalog, Artworks, Quotes, Orders, Payments |
| `prodmanager` | `ROLE_PRODUCTION_MANAGER` | Production Orders, Operator Assignment, Workstations |
| `operator1` / `operator2` | `ROLE_OPERATOR` | Assigned shop-floor operations ("Mes tâches") |
| `warehouse` | `ROLE_WAREHOUSE` | Materials, Stocks, Reservations, Movements |
| `quality` | `ROLE_QUALITY` | Inspections, Defects, Pareto analysis |
| `maintenance` | `ROLE_MAINTENANCE` | Machines, Telemetry, Maintenance Orders, Incidents |
| `customer` | `ROLE_CUSTOMER` | Customer Shop, My Orders, Payment checkout |

### Screenshots

| Public Storefront | 3D Customization Studio | Customer Orders & Payment |
|---|---|---|
| ![Shop Home](documentation/screenshots-v4-m1/shop-1360-1-home.png) | ![Studio](documentation/screenshots-v4-m1/shop-1360-2-studio.png) | ![My Orders](documentation/screenshots-v4-m1/shop-1360-4-myorders.png) |

### Automated Tests

Run the verification suites against the live Docker stack:

```sh
# 103 business-rule, state-machine, RBAC & validation checks (RG01..RG12)
DEMO_PASSWORD=DemoPass@2026! python3 scripts/business_rules_test.py

# Full order-to-delivery end-to-end scenario
DEMO_PASSWORD=DemoPass@2026! python3 scripts/e2e_scenario.py

# Resilience test (Outbox self-healing when production-service is stopped & restarted)
TOKEN_FILE=/tmp/tokens.json STOP_CMD="docker compose stop production-service" START_CMD="docker compose start production-service" python3 scripts/resilience_test.py

# Unit tests (Maven modules + Python simulator + Angular build check)
./scripts/test-all.sh
```

See [`TEST_REPORT.md`](TEST_REPORT.md) and [`STATUS.md`](STATUS.md) for the detailed verification status and honest limits.

<p align="right">(<a href="#readme-top">back to top</a>)</p>

<!-- ROADMAP -->
## Roadmap

- [x] Core ERP/MES microservices (Customer, Catalog, Order, Production, Inventory, IoT/Quality)
- [x] Keycloak 26 OIDC/PKCE authentication & custom PrintFlow theme
- [x] Role-aware AI Assistant (`assistant-service`) with encrypted provider keys & SSRF protection
- [x] 3D Plant Digital Twin (`digital-twin-service` + Three.js), live OEE & DTF film nesting
- [x] Multi-method Payment Service (`TEST_CARD`, `COD`, `BANK_TRANSFER`, YouCan Pay, PayPal, CMI)
- [x] Public storefront, 3D garment studio & self-registration
- [ ] Phase 2 async event bus migration via RabbitMQ (`--profile phase2`)
- [ ] Production merchant credentials for live CMI / YouCan Pay / PayPal & real SMTP relay

See the [open issues](https://github.com/imad-elades/PrintFlow/issues) for a full list of proposed features and known issues.

<p align="right">(<a href="#readme-top">back to top</a>)</p>

<!-- CONTRIBUTING -->
## Contributing

Contributions are what make the open source community such an amazing place to learn, inspire, and create. Any contributions you make are **greatly appreciated**.

1. Fork the Project
2. Create your Feature Branch (`git checkout -b feature/AmazingFeature`)
3. Commit your Changes (`git commit -m 'Add some AmazingFeature'`)
4. Push to the Branch (`git push origin feature/AmazingFeature`)
5. Open a Pull Request

<p align="right">(<a href="#readme-top">back to top</a>)</p>

<!-- LICENSE -->
## License

Developed as an Industrial Digital Transformation engineering project at **ENSA Béni Mellal**. See repository files for usage and attribution details.

<p align="right">(<a href="#readme-top">back to top</a>)</p>

<!-- CONTACT -->
## Contact

**Imad El Ades** — Industrial Digital Transformation Engineer (ENSA Béni Mellal)  
[![LinkedIn][linkedin-shield]][linkedin-url] · imad.elades@gmail.com

Project Link: [https://github.com/imad-elades/PrintFlow](https://github.com/imad-elades/PrintFlow)

<p align="right">(<a href="#readme-top">back to top</a>)</p>

<!-- ACKNOWLEDGMENTS -->
## Acknowledgments

* [Best-README-Template](https://github.com/othneildrew/Best-README-Template)
* [Shields.io](https://shields.io)
* [Spring Boot](https://spring.io/projects/spring-boot) & [Spring Cloud Gateway](https://spring.io/projects/spring-cloud-gateway)
* [Keycloak](https://www.keycloak.org/)
* [Three.js](https://threejs.org/)
* [ENSA Béni Mellal](https://ensabm.ac.ma/)

<p align="right">(<a href="#readme-top">back to top</a>)</p>

<!-- MARKDOWN LINKS & IMAGES -->
[contributors-shield]: https://img.shields.io/github/contributors/imad-elades/PrintFlow.svg?style=for-the-badge
[contributors-url]: https://github.com/imad-elades/PrintFlow/graphs/contributors
[forks-shield]: https://img.shields.io/github/forks/imad-elades/PrintFlow.svg?style=for-the-badge
[forks-url]: https://github.com/imad-elades/PrintFlow/network/members
[stars-shield]: https://img.shields.io/github/stars/imad-elades/PrintFlow.svg?style=for-the-badge
[stars-url]: https://github.com/imad-elades/PrintFlow/stargazers
[issues-shield]: https://img.shields.io/github/issues/imad-elades/PrintFlow.svg?style=for-the-badge
[issues-url]: https://github.com/imad-elades/PrintFlow/issues
[linkedin-shield]: https://img.shields.io/badge/-LinkedIn-black.svg?style=for-the-badge&logo=linkedin&colorB=0A66C2
[linkedin-url]: https://www.linkedin.com/in/imad-elades/
[product-screenshot]: documentation/screenshots-v4-m1/shop-1360-1-home.png

[Java-badge]: https://img.shields.io/badge/Java_21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white
[Java-url]: https://adoptium.net/
[SpringBoot-badge]: https://img.shields.io/badge/Spring_Boot_3.3-6DB33F?style=for-the-badge&logo=springboot&logoColor=white
[SpringBoot-url]: https://spring.io/projects/spring-boot
[Angular-badge]: https://img.shields.io/badge/Angular_18-DD0031?style=for-the-badge&logo=angular&logoColor=white
[Angular-url]: https://angular.dev/
[ThreeJS-badge]: https://img.shields.io/badge/Three.js-000000?style=for-the-badge&logo=threedotjs&logoColor=white
[ThreeJS-url]: https://threejs.org/
[PostgreSQL-badge]: https://img.shields.io/badge/PostgreSQL_16-316192?style=for-the-badge&logo=postgresql&logoColor=white
[PostgreSQL-url]: https://www.postgresql.org/
[Keycloak-badge]: https://img.shields.io/badge/Keycloak_26-4D4D4D?style=for-the-badge&logo=keycloak&logoColor=white
[Keycloak-url]: https://www.keycloak.org/
[Mosquitto-badge]: https://img.shields.io/badge/Mosquitto_MQTT-3C5280?style=for-the-badge&logo=eclipsemosquitto&logoColor=white
[Mosquitto-url]: https://mosquitto.org/
[Expo-badge]: https://img.shields.io/badge/Expo_React_Native-000020?style=for-the-badge&logo=expo&logoColor=white
[Expo-url]: https://expo.dev/
[Python-badge]: https://img.shields.io/badge/Python_3-3776AB?style=for-the-badge&logo=python&logoColor=white
[Python-url]: https://www.python.org/
[Docker-badge]: https://img.shields.io/badge/Docker_Compose-2496ED?style=for-the-badge&logo=docker&logoColor=white
[Docker-url]: https://www.docker.com/
