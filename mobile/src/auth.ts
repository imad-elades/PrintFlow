import * as AuthSession from 'expo-auth-session';
import * as SecureStore from 'expo-secure-store';
import * as WebBrowser from 'expo-web-browser';
import { CLIENT_ID, KEYCLOAK } from './config';

WebBrowser.maybeCompleteAuthSession();
const KEY = 'pf_token';
export const redirectUri = AuthSession.makeRedirectUri({ scheme: 'printflow', path: 'auth' });

export function useKeycloakLogin() {
  const discovery = AuthSession.useAutoDiscovery(KEYCLOAK);
  const [request, , promptAsync] = AuthSession.useAuthRequest(
    { clientId: CLIENT_ID, redirectUri, scopes: ['openid', 'profile', 'email'], usePKCE: true }, discovery);
  const login = async (): Promise<string | null> => {
    const res = await promptAsync();
    if (res.type !== 'success' || !discovery || !request) return null;
    const tok = await AuthSession.exchangeCodeAsync(
      { clientId: CLIENT_ID, code: res.params.code, redirectUri, extraParams: { code_verifier: request.codeVerifier ?? '' } }, discovery);
    await SecureStore.setItemAsync(KEY, tok.accessToken);
    return tok.accessToken;
  };
  return { login, ready: !!request };
}
export const getToken = () => SecureStore.getItemAsync(KEY);
export const logout = () => SecureStore.deleteItemAsync(KEY);
export function roles(token: string): string[] {
  try { const p = JSON.parse(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/'))); return p.realm_access?.roles ?? []; } catch { return []; }
}
