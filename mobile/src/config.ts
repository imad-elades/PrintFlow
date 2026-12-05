/**
 * Runtime configuration (Expo public env vars, set in .env or EAS secrets).
 *  - Android emulator reaches the host as 10.0.2.2; on a real phone use the LAN IP or the public URL of the gateway.
 *  - EXPO_PUBLIC_DEV_PASSWORD_LOGIN=true enables an in-app username/password form (Keycloak "Direct access grants" must be on for
 *    the printflow-mobile client). It exists for demos and tests only; production uses the Authorization Code + PKCE flow.
 */
export const API_URL = (process.env.EXPO_PUBLIC_API_URL ?? 'http://10.0.2.2:8087').replace(/\/$/, '');
export const KEYCLOAK = (process.env.EXPO_PUBLIC_KEYCLOAK_URL ?? 'http://10.0.2.2:9080/realms/PRINTFLOW').replace(/\/$/, '');
export const WEB_URL = (process.env.EXPO_PUBLIC_WEB_URL ?? API_URL).replace(/\/$/, '');
export const CLIENT_ID = 'printflow-mobile';
export const DEV_PASSWORD_LOGIN = process.env.EXPO_PUBLIC_DEV_PASSWORD_LOGIN === 'true';
