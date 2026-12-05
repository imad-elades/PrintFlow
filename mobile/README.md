# PrintFlow mobile (Expo / React Native)

App mobile PrintFlow en français : client (boutique, panier, commandes, paiement) et équipe (tableau de bord, commandes, atelier, paiements). Les onglets dépendent du rôle Keycloak.

## Lancer
    cp .env.example .env     # EXPO_PUBLIC_API_URL = gateway (8087), EXPO_PUBLIC_KEYCLOAK_URL = realm PRINTFLOW
    npm install
    npx expo start           # Expo Go / émulateur ; `w` pour la version web
    npm test                 # logique métier (jest)
    npx tsc --noEmit

Émulateur Android : l'hôte est 10.0.2.2. Téléphone réel : IP LAN ou URL publique du gateway.

## Connexion
Authorization Code + PKCE (S256) sur le client public `printflow-mobile` (redirect `printflow://*`), jetons dans SecureStore, refresh automatique.
`EXPO_PUBLIC_DEV_PASSWORD_LOGIN=true` ajoute un formulaire de démo (demande « Direct access grants » sur le client). À désactiver en production.

## Paiements
Carte test, paiement à la livraison, virement et PayPal sont gérés dans l'app. CMI et YouCan Pay ouvrent la page web de paiement (3-D Secure / formulaire hébergé).

## Build
`eas build -p android|ios` (compte Expo requis). Non fait ici.
