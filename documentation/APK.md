# Installer l'app mobile (APK Android)

Non testé : aucun APK n'a été construit ni installé pendant le développement. Le build Android natif dépasse la mémoire de l'environnement de développement (2 Go). Les deux chemins ci-dessous n'ont pas été exécutés.

L'APK doit connaître l'adresse du gateway (EXPO_PUBLIC_API_URL) et de Keycloak. `10.0.2.2` ne marche que dans l'émulateur Android. Sur un vrai téléphone, il faut une URL joignable (hébergement ou IP du réseau local).

## Option A : GitHub Actions (7 Go de RAM, lien de téléchargement)
1. Mettre le dossier du projet dans un dépôt GitHub (privé), avec `.github/workflows/android-apk.yml` à la racine du dépôt (le dossier `mobile/` à la racine du dépôt, ou adapter `working-directory`).
2. Onglet Actions > "Build Android APK" > Run workflow, remplir `api_url` et `keycloak_url`.
3. Télécharger l'artefact `printflow-apk`, copier l'APK sur le téléphone, autoriser les sources inconnues, installer.

## Option B : EAS Build (Expo)
1. Compte Expo gratuit, `npm i -g eas-cli`, `eas login` (fait par vous, sur votre machine).
2. Dans `mobile/` : remplacer les URL dans `eas.json`, puis `eas build -p android --profile preview`.
3. Ouvrir le lien fourni par EAS sur le téléphone et installer l'APK.

Connexion : par défaut l'app utilise Keycloak (code + PKCE), jamais testé contre un vrai Keycloak. Le formulaire mot de passe (`EXPO_PUBLIC_DEV_PASSWORD_LOGIN=true`) est réservé aux démos.
