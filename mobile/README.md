<a id="readme-top"></a>

<div align="center">

[![Mobile APK (signed)](https://github.com/imad-elades/PrintFlow/actions/workflows/mobile-apk.yml/badge.svg)](https://github.com/imad-elades/PrintFlow/actions/workflows/mobile-apk.yml)
[![Expo SDK 51](https://img.shields.io/badge/Expo-SDK_51-000020?style=flat-square&logo=expo&logoColor=white)](https://expo.dev/)
[![React Native 0.74.5](https://img.shields.io/badge/React_Native-0.74.5-20232A?style=flat-square&logo=react&logoColor=61DAFB)](https://reactnative.dev/)
[![TypeScript](https://img.shields.io/badge/TypeScript-5.3-3178C6?style=flat-square&logo=typescript&logoColor=white)](https://www.typescriptlang.org/)

<h2 align="center">PrintFlow Mobile</h2>

<p align="center">
  Application mobile compagnon (Android / iOS / Web) en français pour clients et équipes d'atelier PrintFlow.
  <br />
  <a href="../README.md"><strong>← Retour au README principal</strong></a>
  ·
  <a href="../documentation/APK.md">Guide Build APK</a>
  ·
  <a href="#tests">Tests unitaires</a>
</p>

</div>

---

<details>
  <summary><strong>Table des matières</strong></summary>
  <ol>
    <li><a href="#features">Fonctionnalités principales</a></li>
    <li><a href="#network">Configuration réseau (LAN / Émulateur / Prod)</a></li>
    <li><a href="#run">Lancer & tester</a></li>
    <li><a href="#auth">Authentification & sécurité biométrique</a></li>
    <li><a href="#apk">Build APK Android (GitHub Actions)</a></li>
  </ol>
</details>

---

## Fonctionnalités principales <a id="features"></a>

- **Démarrage & accueil** : écran de chargement animé (`SplashScreen.tsx` avec sécurité anti-blocage 8 s) et page d'accueil thème PrintFlow (`HomeScreen.tsx`) présentant supports et étapes.
- **Espace client (`ROLE_CUSTOMER`)** : boutique, fiches produits, panier, commandes, suivi visuel et paiements (`CMI`, `YouCan Pay`, `PayPal`, virement, espèces).
- **Espace équipe (`EMP`)** : tableau de bord adapté par rôle (`DashboardScreen.tsx`), « À traiter d'abord », atelier live connecté au jumeau (`/api/twin/state`), tâches opérateur, scanner QR/code-barres stock, qualité, maintenance, messagerie, agile, planning et documents PDF.
- **Profil & biométrie** : édition du profil, photo (`expo-image-picker`, `/api/profile/me/photo`) et verrouillage applicatif (`BiometricGate` avec `expo-local-authentication`).

<div align="center">
  <table>
    <tr>
      <td align="center"><img src="../documentation/screenshots-latest/mobile-dashboard-manager.png" alt="Dashboard Mobile Manager" width="220"/><br/><sub>Vue Manager (« À traiter d'abord » & Atelier live)</sub></td>
      <td align="center"><img src="../documentation/screenshots-latest/mobile-dashboard-operator.png" alt="Dashboard Mobile Opérateur" width="220"/><br/><sub>Vue Opérateur (Atelier en direct en premier)</sub></td>
    </tr>
  </table>
</div>

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Configuration réseau (LAN / Émulateur / Prod) <a id="network"></a>

Aucune IP ni `localhost` ni `keycloak:8080` n'est codé en dur dans l'application : tout passe par `mobile/.env` (ou les variables d'environnement au moment du build).

1. Trouvez l'IP LAN Wi-Fi du PC hébergeant Docker (`ipconfig` sur Windows, `ip -4 addr` sur Linux/macOS).
2. Créez `mobile/.env` à partir de [mobile/.env.example](.env.example) :
   ```env
   EXPO_PUBLIC_API_URL=http://<IP_LAN_PC>:8080
   EXPO_PUBLIC_KEYCLOAK_URL=http://<IP_LAN_PC>:9080/realms/PRINTFLOW
   EXPO_PUBLIC_WEB_URL=http://<IP_LAN_PC>:8080
   EXPO_PUBLIC_DEV_PASSWORD_LOGIN=true
   ```
3. Sur un smartphone réel sur le même Wi-Fi :
   - Autorisez TCP `8080` (gateway) et `9080` (Keycloak) dans le pare-feu sur votre réseau privé/Wi-Fi.
   - Pour le flux navigateur PKCE depuis un téléphone réel, définissez aussi `KC_HOSTNAME=http://<IP_LAN_PC>:9080` et `KEYCLOAK_ISSUER_URI=http://<IP_LAN_PC>:9080/realms/PRINTFLOW` dans le `.env` racine puis redémarrez `keycloak` et les services. En mode démo (`PRINTFLOW_PROFILE=demo`), la connexion directe (`EXPO_PUBLIC_DEV_PASSWORD_LOGIN=true`) fonctionne directement sur `<IP_LAN_PC>:9080`.

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Lancer & tester <a id="run"></a>

```bash
cd mobile
npm install --legacy-peer-deps
npx tsc --noEmit           # Vérification TypeScript strict
npx jest --ci              # Tests unitaires (Jest + jest-expo)
npx expo start             # Expo Go / émulateur (`w` pour web)
```

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Authentification & sécurité biométrique <a id="auth"></a>

- **OIDC PKCE (S256)** via `expo-auth-session` sur le client public `printflow-mobile` (`printflow://auth`), jetons stockés dans `SecureStore`, refresh automatique.
- `EXPO_PUBLIC_DEV_PASSWORD_LOGIN=true` active le formulaire de connexion directe (uniquement si Keycloak autorise *Direct Access Grants*).
- **Verrou biométrique (`src/biometric.tsx`)** : ne lit ni ne modifie les jetons de session ; utilise uniquement des clés `SecureStore` valides (`pf_bio_enabled.<utilisateur>`) et reste *fail-open* si aucun capteur n'est présent/configuré. Détails des correctifs dans [CORRECTIONS_MOBILE.md](CORRECTIONS_MOBILE.md).

<p align="right">(<a href="#readme-top">haut de page</a>)</p>

---

## Build APK Android (GitHub Actions) <a id="apk"></a>

Le workflow [mobile-apk.yml](../.github/workflows/mobile-apk.yml) vérifie `tsc` et `jest` à chaque `push`, puis compile et publie l'`.apk` en artifact si `MOBILE_API_URL` et `MOBILE_KEYCLOAK_URL` sont configurées dans *Settings → Secrets and variables → Actions → Variables* (ou en lancement manuel via *Run workflow*). Voir [documentation/APK.md](../documentation/APK.md).

<p align="right">(<a href="#readme-top">haut de page</a>)</p>
