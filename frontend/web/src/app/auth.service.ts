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
      requireHttps: false,        // local development only: Keycloak runs in start-dev on http://localhost:9080
      showDebugInformation: false,
    };
    this.oauth.configure(auth);
    this.oauth.setupAutomaticSilentRefresh();
    await this.oauth.loadDiscoveryDocumentAndLogin();
    // The browser is being redirected to Keycloak: never start the app (router, guards) without a token.
    if (!this.oauth.hasValidAccessToken()) await new Promise<void>(() => {});
  }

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
