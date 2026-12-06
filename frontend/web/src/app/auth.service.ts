import { Injectable, inject } from '@angular/core';
import { OAuthService, AuthConfig } from 'angular-oauth2-oidc';

declare global { interface Window { __PRINTFLOW__?: { issuer: string; clientId: string } } }

/** Keycloak login: Authorization Code + PKCE (S256), public client, no secret in the browser. */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private oauth = inject(OAuthService);

  async init(): Promise<void> {
    const cfg = window.__PRINTFLOW__ ?? { issuer: 'http://localhost:9080/realms/PRINTFLOW', clientId: 'printflow-web' };
    const auth: AuthConfig = {
      issuer: cfg.issuer,
      clientId: cfg.clientId,
      redirectUri: window.location.origin + '/',
      postLogoutRedirectUri: window.location.origin + '/',
      responseType: 'code',
      scope: 'openid profile email',
      useSilentRefresh: false,
      requireHttps: !/^http:\/\/(localhost|127\.0\.0\.1)(:|\/)/.test(cfg.issuer),   // plain http is accepted for a local Keycloak only; any other issuer must be https
      showDebugInformation: false,
    };
    this.oauth.configure(auth);
    this.oauth.setupAutomaticSilentRefresh();
    // Public pages (landing "/" and "/inscription") open without signing in; every other URL needs a session.
    const publicPath = ['/', '/inscription'].includes(window.location.pathname);
    try {
      await this.oauth.loadDiscoveryDocument();
      await this.oauth.tryLoginCodeFlow();
    } catch (e) {
      if (publicPath) { this.offline = true; return; }     // identity server unreachable: the public pages still work
      throw e;
    }
    if (this.oauth.hasValidAccessToken()) return;
    if (publicPath) return;
    this.oauth.initCodeFlow();
    // The browser is being redirected to Keycloak: never start the app (router, guards) without a token.
    await new Promise<void>(() => {});
  }

  offline = false;
  /** Start the Keycloak login (Authorization Code + PKCE). */
  login(): void { this.oauth.initCodeFlow(); }

  get token(): string { return this.oauth.getAccessToken(); }
  get loggedIn(): boolean { return this.oauth.hasValidAccessToken(); }
  logout(): void { this.oauth.logOut(); }

  get claims(): Record<string, any> {
    const t = this.token;
    if (!t) return {};
    try { return JSON.parse(atob(t.split('.')[1].replace(/-/g, '+').replace(/_/g, '/'))); } catch { return {}; }
  }
  get username(): string { return this.claims['preferred_username'] ?? ''; }
  get roles(): string[] { return this.claims['realm_access']?.roles ?? []; }
  hasAny(...roles: string[]): boolean { return roles.length === 0 || roles.some(r => this.roles.includes('ROLE_' + r)); }
}
