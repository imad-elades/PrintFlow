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
Le keystore de signature de test est conservé **hors du dépôt** (non commité, `*.keystore` / `*.jks` dans `.gitignore`).
