<a id="readme-top"></a>

<div align="center">

[![Mobile APK (signed)](https://github.com/imad-elades/PrintFlow/actions/workflows/mobile-apk.yml/badge.svg)](https://github.com/imad-elades/PrintFlow/actions/workflows/mobile-apk.yml)
[![Java 21](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot 3.3.5](https://img.shields.io/badge/Spring_Boot-3.3.5-6DB33F?style=flat-square&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Angular 18](https://img.shields.io/badge/Angular-18-DD0031?style=flat-square&logo=angular&logoColor=white)](https://angular.dev/)
[![Expo SDK 51](https://img.shields.io/badge/Expo-SDK_51-000020?style=flat-square&logo=expo&logoColor=white)](https://expo.dev/)
[![PostgreSQL 16.4](https://img.shields.io/badge/PostgreSQL-16.4-4169E1?style=flat-square&logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![Keycloak 26](https://img.shields.io/badge/Keycloak-26.0.5-4D4D4D?style=flat-square&logo=keycloak&logoColor=white)](https://www.keycloak.org/)
[![Odoo 17](https://img.shields.io/badge/Odoo-17.0-714B67?style=flat-square&logo=odoo&logoColor=white)](https://www.odoo.com/)

<br />

<a href="https://github.com/imad-elades/PrintFlow">
  <img src="infrastructure/odoo/branding/printflow-logo.svg" alt="PrintFlow Logo" width="88" height="88">
</a>

<h1 align="center">PrintFlow</h1>

<p align="center">
  <strong>Plateforme ERP / MES / IoT de bout en bout pour l'impression textile à la demande</strong>
  <br />
  Clients, catalogue & studio visuel, devis & commandes, production atelier, stocks QR, contrôle qualité, jumeau numérique 3D, mobile Expo, BI & intégration Odoo 17.
  <br />
  <br />
  <a href="documentation/TEST_REPORT.md"><strong>Explorer la documentation »</strong></a>
  ·
  <a href="#getting-started">Démarrer en local</a>
  ·
  <a href="mobile/README.md">App Mobile (APK)</a>
  ·
  <a href="https://github.com/imad-elades/PrintFlow/issues">Signaler un bug</a>
</p>

</div>

---

<details>
  <summary><strong>Table des matières</strong></summary>
  <ol>
    <li>
      <a href="#about-the-project">À propos du projet</a>
      <ul>
        <li><a href="#architecture--services">Architecture & services</a></li>
        <li><a href="#built-with">Construit avec</a></li>
      </ul>
    </li>
    <li>
      <a href="#getting-started">Pour démarrer</a>
      <ul>
        <li><a href="#prerequisites">Prérequis</a></li>
        <li><a href="#installation">Installation & lancement Docker</a></li>
        <li><a href="#seed-data">Jeu de données & historique 12 mois</a></li>
      </ul>
    </li>
    <li>
      <a href="#usage">Utilisation & modules complémentaires</a>
      <ul>
        <li><a href="#demo-accounts">Comptes de démo & rôles</a></li>
        <li><a href="#simulator">Simulateur d'atelier & jumeau 3D</a></li>
        <li><a href="#odoo-powerbi">Odoo 17 ERP & Power BI</a></li>
        <li><a href="#ai-smtp">Assistant IA local & SMTP</a></li>
      </ul>
    </li>
    <li><a href="#tests">Tests & CI/CD</a></li>
    <li><a href="#roadmap">Feuille de route</a></li>
    <li><a href="#contributing">Contribuer</a></li>
    <li><a href="#license">Licence</a></li>
    <li><a href="#contact">Contact</a></li>
    <li><a href="#acknowledgments">Remerciements</a></li>
  </ol>
</details>

---

## À propos du projet <a id="about-the-project"></a>

**PrintFlow** unifie toute la chaîne opérationnelle d'un atelier d'impression textile à la demande (DTF, séchage tunnel, presse à chaud, découpe & finition) :

- **Portail client & boutique** : choix des supports & variantes, dépôt/validation des visuels (BAT), devis PDF, paiement multi-canaux Maroc/international (`CMI`, `YouCan Pay`, `PayPal`, virement, espèces à la livraison) et suivi en direct.
- **Pilotage d'atelier (MES)** : ordres de fabrication (OF), postes de travail, tâches opérateur, incidents, planification, messagerie et gestion agile.
- **Stocks & traçabilité** : matières premières, seuils d'alerte, mouvements de stock, génération et scan de QR / codes-barres.
- **IoT, Qualité & Jumeau numérique 3D** : télémétrie capteurs (`MQTT` + REST `/api/telemetry`), inspections qualité, diagramme de Pareto des défauts, scène 3D Three.js (`/twin`), vue mural atelier (`/wall`) et simulateur configurable (`workshop-sim`).
- **Application Mobile (Android / iOS / Web)** : Expo SDK 51, écran de chargement animé, page d'accueil PrintFlow, connexion Keycloak PKCE, verrouillage biométrique et photo de profil.
- **Écosystème décisionnel & financier** : connecteur **Odoo 17** (`l10n_ma`, facturation, achats sur seuil) et tableau de bord **Power BI** sur 12 mois d'historique.

<div align="center">
  <table>
    <tr>
      <td align="center"><img src="documentation/screenshots-latest/web-dashboard.png" alt="Tableau de bord Web actuel" width="290"/><br/><sub>Tableau de bord & KPIs (12 mois · menu repliable · Ctrl K)</sub></td>
      <td align="center"><img src="documentation/screenshots-latest/web-machines.png" alt="Machines IoT" width="290"/><br/><sub>Machines IoT & statuts temps réel</sub></td>
      <td align="center"><img src="documentation/screenshots-latest/workshop-sim.png" alt="Simulateur atelier" width="290"/><br/><sub>Simulateur d'atelier connecté (<code>workshop-sim</code>)</sub></td>
    </tr>
    <tr>
      <td align="center"><img src="documentation/screenshots-latest/web-quality.png" alt="Inspections qualité" width="290"/><br/><sub>Contrôle qualité & défauts</sub></td>
      <td align="center"><img src="documentation/screenshots-latest/web-stocks.png" alt="Stocks et seuils" width="290"/><br/><sub>Stocks & alertes sous seuil</sub></td>
      <td align="center"><img src="documentation/screenshots-latest/mobile-dashboard-manager.png" alt="Application Mobile Manager" width="145"/><br/><sub>Dashboard Mobile (Expo)</sub></td>
    </tr>
  </table>
</div>

### Architecture & services <a id="architecture--services"></a>

Chaque microservice possède sa propre base PostgreSQL (règle **RG03** : aucune jointure JPA inter-services) et vérifie les rôles Keycloak via `@PreAuthorize` (règle **RG12**).

| Composant | Chemin | Port hôte | Rôle |
| :--- | :--- | :---: | :--- |
| **API Gateway + SPA Angular** | `backend/gateway` | `8080` | Routage, rate-limit, CSP/HSTS, sert `frontend/web` |
| **Customer Service** (M1) | `backend/customer-service` | `127.0.0.1:8081` | Clients, contacts, profil utilisateur & photo (`/api/profile/me`) |
| **Catalog Service** (M1) | `backend/catalog-service` | `127.0.0.1:8082` | Produits, variantes, visuels & validation BAT |
| **Order Service** (M2) | `backend/order-service` | `127.0.0.1:8083` | Devis, commandes clients, machine à états |
| **Production Service** (M2) | `backend/production-service` | `127.0.0.1:8084` | OF, opérations, postes, incidents, planning |
| **Inventory Service** (M3) | `backend/inventory-service` | `127.0.0.1:8085` | Matières, stocks, mouvements, alertes sous seuil |
| **IoT & Quality Service** (M3) | `backend/iot-quality-service` | `127.0.0.1:8086` | Machines, télémétrie MQTT/REST, alertes, inspections & Pareto |
| **Assistant Service** | `backend/assistant-service` | `127.0.0.1:8088` | Assistant IA (OpenAI-compatible / Ollama / LM Studio) |
| **Digital Twin Service** | `backend/digital-twin-service` | `127.0.0.1:8089` | État agrégé du jumeau 3D, OEE, simulation *what-if*, *nesting* |
| **Payment Service** | `backend/payment-service` | `127.0.0.1:8090` | CMI, YouCan Pay, PayPal, virement, COD |
| **Notification Service** | `backend/notification-service` | `127.0.0.1:8091` | Notifications in-app et alertes rôles |
| **Communication Service** | `backend/communication-service` | `127.0.0.1:8092` | Messagerie directe, canaux équipe, tickets |
| **Document Service** | `backend/document-service` | `127.0.0.1:8093` | Exports PDF (devis, bons, qualité, stock) et CSV |
| **Odoo Connector** *(profil `odoo`)* | `backend/odoo-connector` | `127.0.0.1:8094` | Sync PrintFlow → Odoo 17 (factures, paiements, achats) |
| **Keycloak** (`PRINTFLOW`) | `infrastructure/keycloak` | `9080` | Identité OIDC / OAuth2 PKCE + `keycloak-init` |
| **PostgreSQL 16.4** | `infrastructure/postgres` | `127.0.0.1:5433` | Bases isolées par microservice |
| **Mosquitto MQTT** | `infrastructure/mosquitto` | `127.0.0.1:1883` | Broker capteurs IoT |
| **Mailpit** *(dev SMTP)* | Docker (`axllent/mailpit`) | `127.0.0.1:8025` | Boîte de test SMTP (`1025`) |
| **Odoo 17** *(profil `odoo`)* | `infrastructure/odoo` | `127.0.0.1:8069` | ERP financier & comptabilité marocaine (`l10n_ma`) |
| **Web Frontend** | `frontend/web` | via `:8080` | Angular 18, lazy-loading, Three.js, Power BI |
| **Mobile App** | `mobile` | Expo / APK | Expo SDK 51, React Native 0.74.5 |
| **Simulateurs Atelier** | `workshop-sim` / `twin-site` | `8200` / `8100` | Simulateur configurable & bridge temps réel |

### Construit avec <a id="built-with"></a>

* ![Java](https://img.shields.io/badge/Java_21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
* ![Spring Boot](https://img.shields.io/badge/Spring_Boot_3.3.5-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)
* ![Spring Cloud](https://img.shields.io/badge/Spring_Cloud_2023.0.3-6DB33F?style=for-the-badge&logo=spring&logoColor=white)
* ![Angular](https://img.shields.io/badge/Angular_18-DD0031?style=for-the-badge&logo=angular&logoColor=white)
* ![Three.js](https://img.shields.io/badge/Three.js-000000?style=for-the-badge&logo=threedotjs&logoColor=white)
* ![Expo](https://img.shields.io/badge/Expo_SDK_51-000020?style=for-the-badge&logo=expo&logoColor=white)
* ![React Native](https://img.shields.io/badge/React_Native_0.74-20232A?style=for-the-badge&logo=react&logoColor=61DAFB)
* ![PostgreSQL](https://img.shields.io/badge/PostgreSQL_16.4-316192?style=for-the-badge&logo=postgresql&logoColor=white)
* ![Keycloak](https://img.shields.io/badge/Keycloak_26-4D4D4D?style=for-the-badge&logo=keycloak&logoColor=white)
* ![Mosquitto](https://img.shields.io/badge/Eclipse_Mosquitto-3C5280?style=for-the-badge&logo=eclipsemosquitto&logoColor=white)
* ![Odoo](https://img.shields.io/badge/Odoo_17-714B67?style=for-the-badge&logo=odoo&logoColor=white)
* ![Docker](https://img.shields.io/badge/Docker_Compose-2496ED?style=for-the-badge&logo=docker&logoColor=white)

> Détail des versions dans [documentation/versions.md](documentation/versions.md) et des règles métier dans [documentation/architecture/business-rules.md](documentation/architecture/business-rules.md).

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Pour démarrer <a id="getting-started"></a>

### Prérequis <a id="prerequisites"></a>

- **Docker Desktop** (ou Docker Engine + Docker Compose v2)
- **Java 21** (ou conteneur `maven:3.9.9-eclipse-temurin-21` via `./scripts/build-all.sh`)
- **Node.js 20 / 22** & **npm** (pour `frontend/web` et `mobile`)
- **Python 3.10+** (pour les scripts de seed, tests E2E et simulateurs)

### Installation & lancement Docker <a id="installation"></a>

1. **Cloner le dépôt et préparer `.env`**
   ```bash
   git clone https://github.com/imad-elades/PrintFlow.git
   cd PrintFlow
   cp .env.example .env
   ```
   > Renseigner les mots de passe dans `.env` (`DEMO_PASSWORD`, `POSTGRES_ADMIN_PASSWORD`, `SERVICE_CLIENT_SECRET`, `ASSISTANT_SECRET_KEY`, `TWIN_BOT_PASSWORD`, etc. — ne jamais commiter `.env`).

2. **Compiler les services Java** *(inutile si vous utilisez déjà des `.jar` précompilés dans `backend/*/target/`)*
   ```bash
   ./scripts/build-all.sh
   ```
   *(Sous Windows sans JDK 21 local, chaque module se compile via `docker run --rm -v "$PWD/backend:/w" -w /w maven:3.9.9-eclipse-temurin-21 mvn -B -f <service>/pom.xml package`.)*

3. **Démarrer l'infrastructure puis les microservices**
   ```bash
   docker compose up -d postgres keycloak mosquitto mailpit
   docker compose --profile apps up -d --build
   ```

4. **Ouvrir l'application**
   - **Web** : http://localhost:8080
   - **Keycloak** : http://localhost:9080
   - **Mailpit (emails de dev)** : http://localhost:8025
   - **Swagger / OpenAPI** : `http://localhost:808x/v3/api-docs` (ou `/docs/<service>` via le gateway)

### Jeu de données & historique 12 mois <a id="seed-data"></a>

Deux scripts complémentaires et idempotents permettent de remplir toutes les sections :

1. **Seed API complet (données temps présent : utilisateurs, messages, agile, planning, notifications, documents)** :
   ```bash
   python3 scripts/seed_demo_exhaustive.py
   ```
2. **Historique SQL sur 12 mois (pour tableaux de bord & Power BI : ~383 commandes sur 8 statuts, ~365 OF dont 7 en retard, Pareto défauts, ~9 080 mesures télémétrie, alertes stock)** :
   ```bash
   export PGPASSWORD=<POSTGRES_ADMIN_PASSWORD>
   PF_PG_PORT=5433 python3 scripts/seed_history.py
   ```
   *(Sous Windows sans `psql` local, `scripts/seed_history.py` bascule automatiquement sur `docker exec -i printflow-postgres-1 psql`.)*

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Utilisation & modules complémentaires <a id="usage"></a>

### Comptes de démo & rôles <a id="demo-accounts"></a>

Le mot de passe des utilisateurs de démo provient de `DEMO_PASSWORD` dans votre `.env` :

| Utilisateur | Rôle Keycloak | Périmètre principal |
| :--- | :--- | :--- |
| `admin` | `ROLE_ADMIN` | Administration globale, utilisateurs, assistant IA |
| `manager` | `ROLE_MANAGER` | Direction, KPIs, jumeau 3D, Power BI |
| `sales` | `ROLE_SALES` | Clients, catalogue, devis, commandes, visuels, paiements |
| `prodmanager` | `ROLE_PRODUCTION_MANAGER` | Ordres de fabrication, postes, planning |
| `operator1` / `operator2` | `ROLE_OPERATOR` | Tâches d'atelier, incidents, atelier live |
| `warehouse` | `ROLE_WAREHOUSE` | Articles, stocks, scanner QR/code-barres, mouvements |
| `quality` | `ROLE_QUALITY` | Inspections qualité, défauts / Pareto |
| `maintenance` | `ROLE_MAINTENANCE` | Machines, ordres de maintenance, événements |
| `customer` | `ROLE_CUSTOMER` | Portail client, boutique, panier, commandes, profil |

### Simulateur d'atelier & jumeau 3D <a id="simulator"></a>

* **Windows (1 clic)** : double-cliquez sur [start-simulator.bat](start-simulator.bat) à la racine (lit `.env`, démarre `twin-site` sur `:8100` + `workshop-sim` sur `:8200` et ouvre le simulateur).
* **Manuel (Linux / macOS / Windows)** : voir [workshop-sim/README.md](workshop-sim/README.md) et [twin-site/README.md](twin-site/README.md).
* Cochez **« Synchroniser avec le jumeau PrintFlow »** dans `:8200`, puis injectez une panne (*Surchauffe*, *Couper encre*, *Vibration*) pour la voir apparaître en direct dans `/twin`, `/wall` et sur l'application mobile.

### Odoo 17 ERP & Power BI <a id="odoo-powerbi"></a>

* **Odoo 17 (`--profile odoo`, optionnel)** : crée des factures brouillon dès qu'une commande passe `DELIVERED` (TVA 20 %, MAD, `l10n_ma`), suit les statuts de paiement et génère des demandes de prix fournisseurs sur alerte stock. Voir le guide complet dans [documentation/odoo/README.md](documentation/odoo/README.md).
* **Power BI Desktop** : ouvrez [tools/powerbi/PrintFlow-Dashboard.pbit](tools/powerbi/PrintFlow-Dashboard.pbit) et suivez [documentation/POWERBI.md](documentation/POWERBI.md) pour visualiser les 4 onglets sur 12 mois.

### Assistant IA local & SMTP <a id="ai-smtp"></a>

* **Assistant IA (`Ollama` / `LM Studio`)** : avec `ASSISTANT_ALLOW_LOCAL_MODELS=true`, configurez dans *Assistant IA* un fournisseur *OpenAI-compatible* pointant vers `http://host.docker.internal:11434/v1` (Ollama avec `OLLAMA_HOST=0.0.0.0`) ou `http://host.docker.internal:1234/v1` (LM Studio).
* **SMTP** : Mailpit capture tout en dev sur http://localhost:8025 ; pour la production, renseignez `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_AUTH=true`, `SMTP_STARTTLS=true`, `SMTP_FROM` dans `.env`.

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Tests & CI/CD <a id="tests"></a>

```bash
scripts/test-all.sh                                  # Suite globale backend + simulateur + Angular
cd frontend/web && npx vitest run --environment node src/test   # Tests unitaires Web
cd mobile && npx tsc --noEmit && npx jest --ci       # TypeScript + Jest mobile
node workshop-sim/test/engine.test.js                # Moteur simulateur d'atelier
python3 workshop-sim/test/bridge_test.py             # Pont workshop-sim <-> twin-site
```

* **GitHub Actions (APK Android)** : [.github/workflows/mobile-apk.yml](.github/workflows/mobile-apk.yml) exécute automatiquement `tsc --noEmit` et `jest --ci` à chaque `push` sur `main`/`audit/printflow-v4`. Définissez les variables `MOBILE_API_URL` et `MOBILE_KEYCLOAK_URL` (ou lancez *Run workflow* manuellement) pour générer l'artifact `.apk`. Voir [documentation/APK.md](documentation/APK.md).
* **Rapports de vérification** : [documentation/TEST_REPORT.md](documentation/TEST_REPORT.md).

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Feuille de route <a id="roadmap"></a>

- [x] Architecture 12 microservices Java 21 + Gateway Spring Cloud + Keycloak PKCE
- [x] Règles métier **RG01–RG12** & suite automatisée (`business_rules_test.py`)
- [x] Portail client complet, boutique, studio visuels & paiements Maroc (`CMI`, `YouCan Pay`, `PayPal`, `COD`)
- [x] Jumeau numérique 3D (Three.js), Atelier live (`/wall`), simulateur configurable (`workshop-sim`)
- [x] Application mobile Expo SDK 51 (splash animé, page d'accueil, biométrie, photo de profil, scan QR)
- [x] Seed historique 12 mois + modèle Power BI Desktop (`.pbit`)
- [x] Connecteur Odoo 17 (`l10n_ma`) sous profil Docker `--profile odoo`
- [ ] Confirmation terrain des seuils machines (`DTF 68.75 °C`, `Sécheur 200 °C`, `Presse 212.5 °C`) et plan réel de l'atelier dans `workshop.config.json`
- [ ] Durcissement production HTTPS (CSP Gateway configurable, Mosquitto TLS 8883 + ACL, contrôle d'accès par rôle sur `/api/assistant/chat`)

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Contribuer <a id="contributing"></a>

1. Créez une branche depuis `main` (`git checkout -b feat/ma-fonctionnalite`).
2. Vérifiez les tests concernés (`mvn package`, `vitest`, `jest`, `tsc --noEmit`).
3. Ouvrez une Pull Request claire sans inclure de secrets (`.env`, keystores, mots de passe).

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Licence <a id="license"></a>

Projet académique & applicatif **PrintFlow** (ENSA Beni Mellal). Aucun fichier `LICENSE` open-source n'est actuellement défini dans le dépôt — tous droits réservés aux auteurs du projet sauf mention contraire dans les sous-modules d'assets ([mobile/assets/products/CREDITS.md](mobile/assets/products/CREDITS.md)).

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Contact <a id="contact"></a>

- **Dépôt GitHub** : [https://github.com/imad-elades/PrintFlow](https://github.com/imad-elades/PrintFlow)
- **Issues & bugs** : [https://github.com/imad-elades/PrintFlow/issues](https://github.com/imad-elades/PrintFlow/issues)

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Remerciements <a id="acknowledgments"></a>

* [Best-README-Template](https://github.com/othneildrew/Best-README-Template) pour la structure documentaire
* [Spring Boot](https://spring.io/), [Angular](https://angular.dev/), [Three.js](https://threejs.org/), [Expo](https://expo.dev/), [Keycloak](https://www.keycloak.org/), [Odoo Community](https://www.odoo.com/)
* Crédits photographiques catalogue dans [mobile/assets/products/CREDITS.md](mobile/assets/products/CREDITS.md)

<p align="right">(<a href="#readme-top">haut de page</a>)</p>
