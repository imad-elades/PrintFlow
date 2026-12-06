# Prompt Antigravity : build, tests complets, sécurité, fluidité de PrintFlow

Contexte : le dépôt PrintFlow (Angular 18 web, React Native/Expo 51 mobile, 10 services Spring Boot 3 / Java 21, gateway, Postgres, Keycloak, jumeau numérique, twin-site Python, simulateur IoT, kit Power BI). Les données sont des données de démonstration. Lis STATUS.md d'abord.

Règles : ne déclare jamais quelque chose "testé" sans l'avoir exécuté. Pas de secret dans le dépôt. À la fin, livre un rapport "vérifié / non vérifié" avec les sorties réelles des commandes. Corrige ce que tu trouves, un commit par correction, avec un test.

## 1. Build complet (machine locale, au moins 8 Go de RAM)
1. Prérequis : JDK 21, Maven, Node 20, Docker, Android Studio (SDK 34, NDK 26) ou GitHub Actions.
2. `docker compose up -d postgres keycloak` puis `scripts/build-all.sh` (10 jars). Corrige les erreurs de compose : il n'a JAMAIS été lancé.
3. Importer `infrastructure/keycloak/printflow-realm.json`, activer "Direct access grants" pour le client mobile en démo.
4. Lancer tous les services, `python scripts/seed_demo.py` (variables GATEWAY_URL, DEMO_PASSWORD).
5. Web : `cd frontend/web && npm ci && npm run build` (en local, `npm ci` doit marcher, en bac à sable il a échoué sur un script postinstall, vérifie).

## 2. Tests à exécuter et à rapporter
- Unitaires : `./mvnw test` dans chaque module (attendu 123+ tests, 0 échec). Mobile : `npx tsc --noEmit` et `npx jest`. Web : il n'y a AUCUN test unitaire Angular : ajoute des tests (services api, guards, composants clés : commande, paiement, twin, powerbi-panel) avec Karma/Jest.
- Intégration en direct : `scripts/business_rules_test.py` (103 contrôles), `scripts/payment_test.py` (74), `scripts/e2e_scenario.py` (29), `scripts/resilience_test.py` (tue le service production, lancer en dernier), `scripts/assistant_e2e.py`. Purger ensuite avec `scripts/purge_test_data.sh` (le service paiement doit avoir créé ses tables). Rapporte les nombres.
- Sécurité : (a) chaque rôle contre chaque route : matrice 401/403/200 pour ADMIN, MANAGER, SALES, PRODUCTION_MANAGER, QUALITY, OPERATOR, MAINTENANCE, WAREHOUSE, CUSTOMER ; (b) IDOR : un client lit-il la commande d'un autre ? (c) injection SQL/JPQL sur les filtres, XSS dans les champs libres (noms, commentaires, chat assistant), (d) webhooks paiement : signature absente/fausse/rejouée, montant altéré, (e) en-têtes (CSP, HSTS), CORS limité aux origines autorisées, (f) actuator : seul health/info est anonyme (corrigé pour la gateway, vérifie les 10 services), (g) `mvn dependency-check`/`npm audit`/`pip-audit`, (h) trivy sur les images Docker, (i) limite de débit sur /api/public/register et le login.
- Performance / fluidité : k6 ou Locust sur gateway (login, liste commandes, création commande, télémétrie) avec 50 puis 200 utilisateurs virtuels, p95 < 500 ms, 0 % d'erreur 5xx ; Lighthouse sur le web (performance > 80, accessibilité > 90) ; taille des bundles ; test de fluidité mobile (Android Studio profiler, 60 fps sur l'écran Atelier et les listes) sur un vrai téléphone.
- Lien jumeau : `twin-site` (démarre avec TWIN_ADMIN_KEY) : changer une valeur, vérifier en moins de 10 s dans le web (Atelier live, jumeau 3D) et le mobile. Tester la reconnexion si le gateway redémarre.
- Option : remplacer le polling (5 s web, 4 s mobile) par SSE/WebSocket depuis iot-quality via la gateway, avec tests.

## 3. Mobile (APK)
`mobile/` : renseigner EXPO_PUBLIC_API_URL et EXPO_PUBLIC_KEYCLOAK_URL (jamais 10.0.2.2 sur un vrai téléphone), `npx expo prebuild --platform android`, `cd android && ./gradlew assembleRelease` (ou le workflow `.github/workflows/android-apk.yml`, ou `eas build -p android --profile preview`). Installer l'APK sur un vrai téléphone. Tester : connexion Keycloak réelle (code + PKCE, jamais testé), chaque écran par rôle, mode hors ligne, panier, paiement, Atelier live. Le formulaire mot de passe (EXPO_PUBLIC_DEV_PASSWORD_LOGIN) est pour la démo seulement.

## 4. Power BI
Voir `documentation/POWERBI.md`, `tools/powerbi/` et le prompt `antigravity-powerbi-prompt.md` : 7 rapports par rôle, RLS, intégration. Le code passerelle (BiAccess/BiController) filtre les rapports par rôle et passe l'identité RLS dans GenerateToken : à tester contre un vrai tenant. Le tenant de l'école peut bloquer Power BI ou l'inscription d'application.

## 5. Hébergement
Déployer gateway + services + Keycloak + Postgres (Render, Fly.io, VPS ou compose), twin-site (Dockerfile, TWIN_ADMIN_KEY obligatoire), HTTPS partout, CORS_ALLOWED_ORIGINS, secrets en variables d'environnement. Vérifier le webhook YouCan Pay/PayPal/CMI avec de vrais identifiants de test (jamais fournis).

## 6. Ce qui reste à vérifier par l'utilisateur
APK sur téléphone, Power BI réel, Keycloak réel, hébergement, paiements avec vrais identifiants, charge réelle, accessibilité.

## 7. Ajouts de l'audit 2
- Web : `cd frontend/web && npm install && npm test` (16 tests vitest). Ajoute des tests de composants (Karma ou Jest + jest-preset-angular) pour pay, order-new, twin, powerbi-panel.
- Mettre Angular à jour (18.2.14 a 4 avis de sécurité "high", corrigés seulement dans une version majeure plus récente), puis relancer build et tests. Mobile : `npx expo install --fix`, `npm audit`.
- `mvn org.owasp:dependency-check-maven:check` sur chaque service (Spring Boot 3.3.5, non scanné).
- Vérifier la matrice `documentation/ROLE_ROUTE_MATRIX.md` avec de vraies requêtes (401/403/200) pour les 9 rôles.
