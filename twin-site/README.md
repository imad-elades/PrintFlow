<a id="readme-top"></a>

<div align="center">

[![Python 3](https://img.shields.io/badge/Python-3.10%2B-3776AB?style=flat-square&logo=python&logoColor=white)](https://www.python.org/)
[![Stdlib Only](https://img.shields.io/badge/Dependencies-Stdlib_Only-2ea44f?style=flat-square)](#)
[![Docker Ready](https://img.shields.io/badge/Docker-Ready-2496ED?style=flat-square&logo=docker&logoColor=white)](Dockerfile)

<h2 align="center">PrintFlow Twin Site (<code>twin-site</code>)</h2>

<p align="center">
  Site autonome de pilotage atelier et passerelle télémétrie vers la Gateway PrintFlow.
  <br />
  <a href="../README.md"><strong>← Retour au README principal</strong></a>
  ·
  <a href="../workshop-sim/README.md">Workshop Simulator</a>
  ·
  <a href="../start-simulator.bat">Lanceur Windows (.bat)</a>
</p>

</div>

---

<details>
  <summary><strong>Table des matières</strong></summary>
  <ol>
    <li><a href="#overview">Présentation</a></li>
    <li><a href="#run">Lancement local & Docker</a></li>
    <li><a href="#auth">Rôles Keycloak & sécurité</a></li>
    <li><a href="#limits">Limites connues</a></li>
  </ol>
</details>

---

## Présentation <a id="overview"></a>

`twin-site` fournit un panneau de contrôle externe de l'atelier connecté à PrintFlow :
- Modification des valeurs machines (`status`, `temperature`, `speed`, `counter`, encre, pression, vibration…) et injection de pannes (*overheat*, *stop*, *low ink*, *vibration*) ou simulation automatique.
- Poussée en direct vers PrintFlow (`POST /api/telemetry` via la Gateway), reflétée en quelques secondes dans **Atelier live** (`/wall`), le **Jumeau 3D** (`/twin`), les alertes/KPIs et l'application mobile.
- Section **« Vu dans PrintFlow »** : relit la dernière télémétrie réellement enregistrée par l'application comme preuve du lien.
- Vue **`/workshop`** (`http://localhost:8100/workshop`) : lecture des OF, stocks et KPIs depuis PrintFlow, avec rejeu de scénarios via l'API.

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Lancement local & Docker <a id="run"></a>

### Local
```bash
PF_GATEWAY=http://localhost:8080 \
PF_KEYCLOAK=http://localhost:9080 \
PF_USER=twin-site \
PF_PASSWORD=<TWIN_BOT_PASSWORD> \
TWIN_ADMIN_KEY=<secret> \
python3 twin-site/server.py
```
*(Ou utilisez [start-simulator.bat](../start-simulator.bat) sous Windows.)*

### Docker
```bash
docker build -t printflow-twin twin-site
docker run -p 8100:8100 \
  -e PF_GATEWAY=https://<your-gateway> \
  -e PF_KEYCLOAK=https://<your-keycloak> \
  -e PF_USER=<twin-site> \
  -e PF_PASSWORD=<secret> \
  -e TWIN_ADMIN_KEY=<secret> \
  printflow-twin
```

**Variables d'environnement** : `PORT` (`8100`), `PF_REALM` (`PRINTFLOW`), `PF_CLIENT` (`printflow-cli`, nécessite *Direct Access Grants*), `PF_APP_URL` (lien affiché en en-tête), `TWIN_INTERVAL` (secondes, défaut `3`), `TWIN_ADMIN_KEY` (si définie, toutes les écritures exigent l'en-tête `X-Twin-Key`).

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Rôles Keycloak & sécurité <a id="auth"></a>

- **Pilotage machines (`/`)** : requiert `ROLE_ADMIN` ou `ROLE_MAINTENANCE` (ingestion télémétrie).
- **Vue atelier (`/workshop`)** : lit également les OF, stocks et KPIs (`ROLE_MAINTENANCE` seul reçoit `HTTP 403` sur les OF — vérifié).
- **Compte dédié recommandé** : utilisez un compte technique non-admin (`TWIN_BOT_USER=twin-site` / `TWIN_BOT_PASSWORD` dans `.env`, provisionné automatiquement par `keycloak-init`) portant `ROLE_MAINTENANCE`, `ROLE_PRODUCTION_MANAGER`, `ROLE_WAREHOUSE` et `ROLE_QUALITY` (jamais un mot de passe admin personnel).
- **Protection des écritures** : lorsque `PF_PASSWORD` est défini, le serveur **refuse de démarrer sans `TWIN_ADMIN_KEY`** (sauf `TWIN_ALLOW_OPEN=1` réservé aux démos locales). Les machines doivent déjà exister dans PrintFlow (**RG10**).

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Limites connues <a id="limits"></a>

- Les mesures sont simulées (aucun capteur physique raccordé).
- En déploiement distant, la Gateway doit être joignable en HTTPS depuis l'hôte exécutant `twin-site`.

<p align="right">(<a href="#readme-top">haut de page</a>)</p>
