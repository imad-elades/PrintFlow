# Contribuer à PrintFlow

Merci pour votre contribution à **PrintFlow** ! Ce guide garantit la qualité des microservices Java, du frontend Angular, de l'application mobile Expo et des simulateurs sans perturber la branche `main`.

## Flux de travail Git

1. Créez une branche depuis `main` à jour :
   ```bash
   git checkout main && git pull
   git checkout -b feat/mon-sujet
   ```
2. Gardez des commits atomiques et explicites (`feat(...)`, `fix(...)`, `docs(...)`, `perf(...)`).
3. **Travail en binôme (`Co-authored-by`)** : lorsque deux membres travaillent ensemble sur une fonctionnalité, ajoutez une ligne de co-auteur dans le message de commit (en laissant une ligne vide avant) :
   ```text
   feat(order): add validation rule

   Co-authored-by: Nom <email@users.noreply.github.com>
   ```
4. Ouvrez une Pull Request vers `main` en utilisant le modèle de PR, puis faites relire et merger.

## Vérifications avant d'ouvrir une PR

- **Backend Java 21** (dans le module modifié) :
  ```bash
  mvn -B -f backend/<service>/pom.xml package
  ```
- **Frontend Web Angular 18** :
  ```bash
  cd frontend/web
  npx vitest run --environment node src/test
  npx ng build --configuration production
  ```
- **Mobile Expo** :
  ```bash
  cd mobile
  npx tsc --noEmit
  npx jest --ci
  ```
- **Simulateur d'atelier** :
  ```bash
  node workshop-sim/test/engine.test.js
  python3 workshop-sim/test/bridge_test.py
  ```

## Règles strictes
- **Aucun secret** (`.env`, mots de passe, clés keystore, tokens) ne doit être commité.
- **Aucune dépendance circulaire / relation JPA inter-services** (règle **RG03**).
- Vérifiez la matrice RBAC Keycloak (`@PreAuthorize`, règle **RG12**) pour tout nouvel endpoint.
