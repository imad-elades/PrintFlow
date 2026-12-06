# Installer et construire l'app mobile (APK Android)

Les URL du gateway et de Keycloak sont lues au moment du build depuis `mobile/.env` (`EXPO_PUBLIC_API_URL`, `EXPO_PUBLIC_KEYCLOAK_URL`, `EXPO_PUBLIC_WEB_URL`), sans IP codée en dur ni `localhost` ni `keycloak:8080`.

## Préparer les URLs (téléphone réel sur le même Wi-Fi ou émulateur)

1. Récupérez l'IP LAN Wi-Fi du PC (`ipconfig` sous Windows, `hostname -I` / `ip -4 addr` sous Linux).
2. Copiez `mobile/.env.example` vers `mobile/.env` et remplacez `<LAN_IP>` par cette IP LAN :
   ```env
   EXPO_PUBLIC_API_URL=http://<LAN_IP>:8080
   EXPO_PUBLIC_KEYCLOAK_URL=http://<LAN_IP>:9080/realms/PRINTFLOW
   EXPO_PUBLIC_WEB_URL=http://<LAN_IP>:8080
   EXPO_PUBLIC_DEV_PASSWORD_LOGIN=false
   ```
   - Sur le PC, vérifiez que le pare-feu autorise les ports TCP `8080` (gateway) et `9080` (Keycloak) sur le Wi-Fi.
   - Si vous utilisez PKCE navigateur depuis le téléphone, configurez également `KC_HOSTNAME=http://<LAN_IP>:9080` et `KEYCLOAK_ISSUER_URI=http://<LAN_IP>:9080/realms/PRINTFLOW` dans le `.env` racine.

## Build local Gradle (`assembleRelease`)

Avec JDK 17 et Android SDK (API 34, Build-Tools 34.0.0) :
```bash
cd mobile
npx expo prebuild --platform android --clean
cd android
./gradlew assembleRelease
```

L'APK généré se trouve dans `mobile/android/app/build/outputs/apk/release/app-release.apk`.

## Signature de test (hors dépôt)

Générez un keystore **en dehors du dépôt** (par ex. dans `~/.android/`) et passez ses informations par variables d'environnement au moment du build (`*.keystore` et `*.jks` sont dans `.gitignore`, aucun mot de passe n'est stocké dans le dépôt) :
```bash
keytool -genkeypair -v -keystore "$HOME/.android/printflow-release-test.keystore" -alias printflow-release -keyalg RSA -keysize 2048 -validity 10000
export PRINTFLOW_KEYSTORE_PATH="$HOME/.android/printflow-release-test.keystore"
export PRINTFLOW_KEY_ALIAS="printflow-release"
export PRINTFLOW_KEYSTORE_PASS="<votre-mot-de-passe>"
export PRINTFLOW_KEY_PASS="$PRINTFLOW_KEYSTORE_PASS"
cd mobile/android && ./gradlew assembleRelease
```
