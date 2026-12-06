# PrintFlow mobile (Expo / React Native)

App mobile PrintFlow (Expo SDK 51 / React Native 0.74.5) en français : espace client (boutique, panier, commandes, paiement) et espace équipe (tableau de bord, commandes, atelier, paiements).

## Configuration réseau (Wi-Fi LAN / émulateur / prod)

Aucune IP ni `localhost` ni `keycloak:8080` n'est codé en dur dans l'application : tout passe par `mobile/.env` (ou les variables d'environnement au moment du build).

1. Trouvez l'IP LAN Wi-Fi du PC qui héberge Docker (`ipconfig` sur Windows, `ip -4 addr` sur Linux/macOS).
2. Créez `mobile/.env` à partir de `mobile/.env.example` :
   ```env
   EXPO_PUBLIC_API_URL=http://<IP_LAN_PC>:8080
   EXPO_PUBLIC_KEYCLOAK_URL=http://<IP_LAN_PC>:9080/realms/PRINTFLOW
   EXPO_PUBLIC_WEB_URL=http://<IP_LAN_PC>:8080
   EXPO_PUBLIC_DEV_PASSWORD_LOGIN=true
   ```
3. Sur un téléphone réel sur le même Wi-Fi :
   - Le gateway écoute sur le port `8080` et Keycloak sur le port `9080` (assurez-vous que le pare-feu Windows autorise TCP `8080` et `9080` sur le réseau privé/Wi-Fi).
   - Pour utiliser le flux navigateur PKCE depuis un téléphone réel, définissez aussi `KC_HOSTNAME=http://<IP_LAN_PC>:9080` et `KEYCLOAK_ISSUER_URI=http://<IP_LAN_PC>:9080/realms/PRINTFLOW` dans le `.env` racine puis redémarrez `keycloak` et les services ; en mode démo (`PRINTFLOW_PROFILE=demo`), la connexion directe (`EXPO_PUBLIC_DEV_PASSWORD_LOGIN=true`) fonctionne directement sur `<IP_LAN_PC>:9080`.

## Lancer et tester
    npm install
    npm test                 # Jest (tests unitaires)
    npx tsc --noEmit         # Vérification TypeScript
    npx expo start           # Expo Go / émulateur ; `w` pour web

## Connexion
Authorization Code + PKCE (S256) sur le client public `printflow-mobile` (`printflow://auth`), jetons dans SecureStore, refresh automatique.
`EXPO_PUBLIC_DEV_PASSWORD_LOGIN=true` active le formulaire de connexion directe (uniquement lorsque Keycloak a `PRINTFLOW_PROFILE=demo` ou `dev`).
