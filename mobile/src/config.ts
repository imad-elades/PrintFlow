// Android emulator reaches the host as 10.0.2.2; on a real device use the LAN IP of the machine running docker compose.
export const API_URL = process.env.EXPO_PUBLIC_API_URL ?? 'http://10.0.2.2:8080';
export const KEYCLOAK = process.env.EXPO_PUBLIC_KEYCLOAK_URL ?? 'http://10.0.2.2:9080/realms/PRINTFLOW';
export const CLIENT_ID = 'printflow-mobile';
