# Politique de sécurité — PrintFlow

## Versions supportées

| Version / Branche | Supportée |
| :--- | :---: |
| `main` (courante) | ✅ |
| Branches archivées | ❌ |

## Signaler une vulnérabilité

Si vous découvrez une faille de sécurité dans **PrintFlow** (contrôle d'accès Keycloak, fuite de secret, upload de fichier, exposition MQTT/API, stockage mobile, connecteur Odoo), **n'ouvrez pas d'Issue publique** contenant les détails exploitables.

1. Utilisez l'onglet **Security → Advisories → Report a vulnerability** sur GitHub :
   https://github.com/imad-elades/PrintFlow/security/advisories/new
2. Incluez :
   - Le service ou écran concerné (`backend/*`, `frontend/web`, `mobile`, `twin-site`, `workshop-sim`),
   - Les étapes minimales pour reproduire le problème,
   - L'impact estimé.

## Bonnes pratiques appliquées dans le dépôt
- Authentification **Keycloak OIDC/PKCE** et contrôle d'accès `@PreAuthorize` sur chaque microservice.
- Ports des microservices et bases PostgreSQL / Mosquitto / Odoo liés à `127.0.0.1` par défaut dans `docker-compose.yml`.
- Clé `X-Twin-Key` obligatoire sur `twin-site` dès qu'un mot de passe Gateway est configuré.
- Stockage des jetons mobiles exclusivement via `expo-secure-store`.
