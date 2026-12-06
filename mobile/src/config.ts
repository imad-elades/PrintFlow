/**
 * Runtime configuration read strictly from EXPO_PUBLIC_* environment variables (set in mobile/.env or EAS/CI env).
 * Never hardcode localhost, 127.0.0.1, internal Docker hostnames (keycloak), or a fixed LAN IP in source code.
 *  - Real phone on same Wi-Fi: use the PC's LAN IPv4 address (e.g. http://<LAN_IP>:8080 and :9080/realms/PRINTFLOW).
 *  - Android emulator: use either the PC's LAN IPv4 or http://10.0.2.2:<port> configured in mobile/.env.
 */
const FORBIDDEN_HOSTS = new Set(['localhost', '127.0.0.1', '0.0.0.0', '::1', 'keycloak']);

export function validateDeviceUrl(name: string, raw?: string): string {
  const val = (raw ?? '').trim().replace(/\/+$/, '');
  if (!val) throw new Error(`${name} est manquante (définissez ${name} dans mobile/.env avec l'IP LAN du PC ou une URL HTTPS).`);
  let parsed: URL;
  try {
    parsed = new URL(val);
  } catch {
    throw new Error(`${name} invalide : "${val}".`);
  }
  if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
    throw new Error(`${name} doit utiliser http:// ou https://.`);
  }
  const host = parsed.hostname.toLowerCase();
  if (FORBIDDEN_HOSTS.has(host)) {
    throw new Error(`${name} ne doit pas utiliser "${host}" : injoignable depuis un téléphone.`);
  }
  return val;
}

export interface MobileConfig {
  apiUrl: string;
  keycloakUrl: string;
  webUrl: string;
  clientId: string;
  devPasswordLogin: boolean;
  configError: string | null;
}

export function resolveConfig(env: Record<string, string | undefined>): MobileConfig {
  const errors: string[] = [];
  let apiUrl = '';
  let keycloakUrl = '';
  let webUrl = '';
  try {
    apiUrl = validateDeviceUrl('EXPO_PUBLIC_API_URL', env.EXPO_PUBLIC_API_URL);
  } catch (e: any) {
    errors.push(e.message);
  }
  try {
    keycloakUrl = validateDeviceUrl('EXPO_PUBLIC_KEYCLOAK_URL', env.EXPO_PUBLIC_KEYCLOAK_URL);
  } catch (e: any) {
    errors.push(e.message);
  }
  try {
    webUrl = env.EXPO_PUBLIC_WEB_URL?.trim()
      ? validateDeviceUrl('EXPO_PUBLIC_WEB_URL', env.EXPO_PUBLIC_WEB_URL)
      : apiUrl;
  } catch (e: any) {
    errors.push(e.message);
  }
  return {
    apiUrl,
    keycloakUrl,
    webUrl,
    clientId: 'printflow-mobile',
    devPasswordLogin: env.EXPO_PUBLIC_DEV_PASSWORD_LOGIN === 'true',
    configError: errors.length ? errors.join(' ') : null,
  };
}

const resolved = resolveConfig({
  EXPO_PUBLIC_API_URL: process.env.EXPO_PUBLIC_API_URL,
  EXPO_PUBLIC_KEYCLOAK_URL: process.env.EXPO_PUBLIC_KEYCLOAK_URL,
  EXPO_PUBLIC_WEB_URL: process.env.EXPO_PUBLIC_WEB_URL,
  EXPO_PUBLIC_DEV_PASSWORD_LOGIN: process.env.EXPO_PUBLIC_DEV_PASSWORD_LOGIN,
});

export const API_URL = resolved.apiUrl;
export const KEYCLOAK = resolved.keycloakUrl;
export const WEB_URL = resolved.webUrl;
export const CLIENT_ID = resolved.clientId;
export const DEV_PASSWORD_LOGIN = resolved.devPasswordLogin;
export const CONFIG_ERROR = resolved.configError;
