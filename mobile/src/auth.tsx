import React, { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import * as AuthSession from 'expo-auth-session';
import * as WebBrowser from 'expo-web-browser';
import { CLIENT_ID, CONFIG_ERROR, KEYCLOAK } from './config';
import { storage } from './storage';
import { parseJwt, rolesOf, isStaff } from './domain';

WebBrowser.maybeCompleteAuthSession();
const KEY = 'pf_session';
interface Session { access: string; refresh?: string; exp: number; }
interface AuthCtx {
  ready: boolean; token: string | null; username: string; roles: string[]; staff: boolean;
  loginPkce(): Promise<string | null>; loginPassword(u: string, p: string): Promise<string | null>; logout(): Promise<void>;
  getToken(): Promise<string | null>; pkceReady: boolean;
}
const Ctx = createContext<AuthCtx>(null as any);
export const useAuth = () => useContext(Ctx);
export const redirectUri = AuthSession.makeRedirectUri({ scheme: 'printflow', path: 'auth' });

function toSession(t: { access_token?: string; accessToken?: string; refresh_token?: string; refreshToken?: string }): Session {
  const access = (t.access_token ?? t.accessToken)!; const claims = parseJwt(access);
  return { access, refresh: t.refresh_token ?? t.refreshToken, exp: (claims.exp ?? 0) * 1000 };
}
async function tokenCall(body: Record<string, string>) {
  if (!KEYCLOAK) throw new Error(CONFIG_ERROR ?? 'EXPO_PUBLIC_KEYCLOAK_URL non configurée.');
  const r = await fetch(`${KEYCLOAK}/protocol/openid-connect/token`, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: new URLSearchParams({ client_id: CLIENT_ID, ...body }).toString() });
  if (!r.ok) throw new Error(r.status === 401 || r.status === 400 ? 'Identifiants incorrects.' : `Serveur d'identité indisponible (${r.status}).`);
  return r.json();
}

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [session, setSession] = useState<Session | null>(null); const [ready, setReady] = useState(false);
  const ref = useRef<Session | null>(null); ref.current = session;
  const discovery = useMemo<AuthSession.DiscoveryDocument | null>(
    () =>
      KEYCLOAK
        ? {
            authorizationEndpoint: `${KEYCLOAK}/protocol/openid-connect/auth`,
            tokenEndpoint: `${KEYCLOAK}/protocol/openid-connect/token`,
            revocationEndpoint: `${KEYCLOAK}/protocol/openid-connect/revoke`,
            endSessionEndpoint: `${KEYCLOAK}/protocol/openid-connect/logout`,
          }
        : null,
    [],
  );
  const [request, , prompt] = AuthSession.useAuthRequest({ clientId: CLIENT_ID, redirectUri, scopes: ['openid', 'profile', 'email'], usePKCE: true }, discovery);

  const save = useCallback(async (s: Session | null) => { setSession(s); if (s) await storage.set(KEY, JSON.stringify(s)); else await storage.del(KEY); }, []);
  useEffect(() => { (async () => { try { const raw = await storage.get(KEY); if (raw) { const s: Session = JSON.parse(raw); if (s.exp > Date.now() || s.refresh) setSession(s); } } finally { setReady(true); } })(); }, []);

  const getToken = useCallback(async () => {
    const s = ref.current; if (!s) return null;
    if (s.exp - 30_000 > Date.now()) return s.access;
    if (!s.refresh) { await save(null); return null; }
    try { const n = toSession(await tokenCall({ grant_type: 'refresh_token', refresh_token: s.refresh })); await save(n); return n.access; }
    catch { await save(null); return null; }
  }, [save]);

  const loginPkce = useCallback(async () => {
    if (!discovery || !request) throw new Error('Serveur d\'identité injoignable.');
    const res = await prompt(); if (res.type !== 'success') return null;
    const tok = await AuthSession.exchangeCodeAsync({ clientId: CLIENT_ID, code: res.params.code, redirectUri, extraParams: { code_verifier: request.codeVerifier ?? '' } }, discovery);
    const s = toSession(tok as any); await save(s); return s.access;
  }, [discovery, request, prompt, save]);
  const loginPassword = useCallback(async (username: string, password: string) => {
    const s = toSession(await tokenCall({ grant_type: 'password', username, password, scope: 'openid profile email' })); await save(s); return s.access;
  }, [save]);
  const logout = useCallback(async () => { const rt = ref.current?.refresh;
    if (rt && KEYCLOAK) { try { await fetch(`${KEYCLOAK}/protocol/openid-connect/logout`, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: new URLSearchParams({ client_id: CLIENT_ID, refresh_token: rt }).toString() }); } catch { /* offline: local sign-out still happens */ } }
    await save(null); }, [save]);

  const value = useMemo<AuthCtx>(() => {
    const token = session?.access ?? null; const roles = token ? rolesOf(token) : [];
    return { ready, token, roles, staff: isStaff(roles), username: token ? (parseJwt(token).preferred_username ?? '') : '', loginPkce, loginPassword, logout, getToken, pkceReady: !!request };
  }, [session, ready, loginPkce, loginPassword, logout, getToken, request]);
  return <Ctx.Provider value={value}>{children}</Ctx.Provider>;
}
