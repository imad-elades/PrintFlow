# PrintFlow, simulateur d'atelier (autonome)

Page web autonome : plan de l'atelier, postes avec capacités, capteurs (température, vibration, puissance, encres, film), commandes, pannes, indicateurs (débit, WIP, rendement, goulot). Synchronisable avec le jumeau numérique PrintFlow.

Lancer : `cd workshop-sim && python3 server.py` puis http://127.0.0.1:8200/ (`?preroll=7200` simule 2 h d'avance).
Synchronisation : lancer d'abord `twin-site/server.py` (voir son README), puis `TWIN_URL=http://127.0.0.1:8100 TWIN_KEY=<X-Twin-Key du twin-site> python3 server.py`, cocher "Synchroniser avec le jumeau PrintFlow". Le navigateur envoie l'état des machines à `server.py`, qui le transmet à `twin-site /api/set`, qui le pousse à PrintFlow (`/api/telemetry`). La clé reste côté serveur. "Rendre la main au jumeau" remet la simulation automatique du twin-site.
Tests : `node test/engine.test.js` et `python3 test/bridge_test.py`.

## Configuration : workshop.config.json (rien n'est codé en dur)
Postes, zones, coordonnées, cycles, tailles de lot, taux de rebut, seuils, opérateurs, arrivée des commandes. Modifiable dans la page (zone JSON) ou en chargeant un fichier.
- Source `repo` : codes machines M-DTF-01/02, M-DRY-01, M-PRESS-01, temps de cycle, températures de base, puissances, consommation d'encre (iot-simulator/simulator.py), seuils de surchauffe DTF 68,75, séchoir 200, presse 212,5 (seuils du dépôt, non confirmés par Imad).
- ASSUMPTION : tailles de lot (séchoir 10 pièces), taux de rebut, 3 opérateurs, besoin d'opérateur, postes Contrôle et Emballage (manuels, non envoyés au jumeau car ce ne sont pas des machines PrintFlow), arrivée de 6 commandes/h de 5 à 40 pièces, recharge automatique d'encre après 900 s, plan et coordonnées, ambiance 24 °C.
- Les postes MANUAL ne sont pas envoyés au jumeau (RG10 : seules les machines connues de PrintFlow sont acceptées).
