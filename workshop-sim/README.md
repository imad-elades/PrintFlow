<a id="readme-top"></a>

<div align="center">

[![Python 3](https://img.shields.io/badge/Python-3.10%2B-3776AB?style=flat-square&logo=python&logoColor=white)](https://www.python.org/)
[![HTML5 Canvas](https://img.shields.io/badge/UI-HTML5_%2F_JS-E34F26?style=flat-square&logo=html5&logoColor=white)](#)
[![Zero Dependencies](https://img.shields.io/badge/Dependencies-Stdlib_Only-2ea44f?style=flat-square)](#)

<h2 align="center">PrintFlow Workshop Simulator (<code>workshop-sim</code>)</h2>

<p align="center">
  Simulateur d'atelier configurable et autonome synchronisé avec le jumeau numérique PrintFlow.
  <br />
  <a href="../README.md"><strong>← Retour au README principal</strong></a>
  ·
  <a href="../twin-site/README.md">Twin Site Bridge</a>
  ·
  <a href="../start-simulator.bat">Lanceur Windows (.bat)</a>
</p>

</div>

---

<details>
  <summary><strong>Table des matières</strong></summary>
  <ol>
    <li><a href="#features">Fonctionnalités</a></li>
    <li><a href="#quick-start">Lancement rapide & synchronisation</a></li>
    <li><a href="#config">Configuration (<code>workshop.config.json</code>)</a></li>
    <li><a href="#tests">Tests automatisés</a></li>
  </ol>
</details>

---

## Fonctionnalités <a id="features"></a>

- Plan interactif de l'atelier configurable par zones (`STOCK`, `IMPRESSION`, `SECHAGE`, `PRESSE`, `FINITION`).
- Postes avec capacités, temps de cycle, lots, besoin opérateur et capteurs en direct (température, vibration, puissance, énergie, encres C/M/Y/K/W, film).
- Injection de pannes en 1 clic (*Surchauffe*, *Vibration*, *Couper encre*, *Arrêt*, *Maintenance*, *Rétablir*).
- Indicateurs temps réel : débit pièces/h, WIP, rebuts, rendement, commandes terminées, goulot probable et tableau « Vu dans PrintFlow ».

<div align="center">
  <img src="../documentation/screenshots-latest/workshop-sim.png" alt="Simulateur d'atelier PrintFlow" width="760"/>
</div>

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Lancement rapide & synchronisation <a id="quick-start"></a>

### Sous Windows (1 clic)
Double-cliquez sur [start-simulator.bat](../start-simulator.bat) à la racine du projet : il démarre automatiquement `twin-site` (`:8100`) et `workshop-sim` (`:8200`) avec les identifiants de `.env` et ouvre http://127.0.0.1:8200/.

### En ligne de commande (Linux / macOS / Windows)
1. **Simulateur autonome seul** :
   ```bash
   cd workshop-sim
   python3 server.py
   ```
   Ouvrez http://127.0.0.1:8200/ (`?preroll=7200` simule 2 h d'historique dès l'ouverture).

2. **Mode synchronisé avec PrintFlow** :
   - Démarrez d'abord `twin-site/server.py` (voir [twin-site/README.md](../twin-site/README.md)).
   - Lancez `workshop-sim/server.py` avec la clé côté serveur :
     ```bash
     TWIN_URL=http://127.0.0.1:8100 TWIN_KEY=<X-Twin-Key du twin-site> python3 server.py
     ```
   - Cochez **« Synchroniser avec le jumeau PrintFlow »** : le navigateur pousse l'état des machines vers `/api/sync`, qui le transmet à `twin-site` (`POST /api/set`), puis à PrintFlow (`POST /api/telemetry`). La clé `X-Twin-Key` reste côté serveur. **« Rendre la main au jumeau »** redonne le contrôle au simulateur de `twin-site`.

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Configuration (`workshop.config.json`) <a id="config"></a>

Rien n'est codé en dur : postes, zones, coordonnées, temps de cycle, lots, taux de rebut, seuils, opérateurs et arrivée de commandes se règlent dans [workshop.config.json](workshop.config.json) (ou directement via la zone JSON / import de fichier dans l'interface).

- **Source `repo`** : codes machines `M-DTF-01/02`, `M-DRY-01`, `M-PRESS-01`, temps de cycle, températures nominales, puissances, consommation d'encre (`iot-simulator/simulator.py`), seuils de surchauffe (`DTF 68,75 °C`, `sécheur 200 °C`, `presse 212,5 °C` — seuils du dépôt à confirmer selon vos machines réelles).
- **Valeurs taguées `assumption`** : tailles de lot (séchoir `10` pièces), taux de rebut, `3` opérateurs, besoin d'opérateur, postes manuels `QC-01` et `PACK-01`, arrivée de `6` commandes/h de `5` à `40` pièces, recharge auto d'encre après `900 s`, plan/coordonnées, ambiance `24 °C`.
- Les postes `MANUAL` ne sont jamais envoyés au jumeau (règle **RG10** : seules les machines enregistrées dans PrintFlow sont acceptées).

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Tests automatisés <a id="tests"></a>

```bash
node workshop-sim/test/engine.test.js    # 13 tests unitaires du moteur déterministe
python3 workshop-sim/test/bridge_test.py # Tests du pont HTTP workshop-sim <-> twin-site
```

<p align="right">(<a href="#readme-top">haut de page</a>)</p>
