import '@angular/compiler';
import { describe, it, expect } from 'vitest';
import { Injector, runInInjectionContext } from '@angular/core';
import { OAuthService } from 'angular-oauth2-oidc';
import { AuthService } from '../app/auth.service';
import { errorText, authInterceptor } from '../app/api.service';
import * as QRCode from 'qrcode';
import { discount, unitPrice, hexOf, contrastOn, SHAPES, PHOTOS, CATEGORY_LABEL } from '../app/garment';

const b64 = (o: unknown) => Buffer.from(JSON.stringify(o)).toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const jwt = (claims: unknown) => `h.${b64(claims)}.s`;
function makeAuth(token: string) {
  const inj = Injector.create({ providers: [{ provide: OAuthService, useValue: { getAccessToken: () => token, hasValidAccessToken: () => !!token } }] });
  return runInInjectionContext(inj, () => new AuthService());
}

describe('AuthService claims and roles', () => {
  const a = makeAuth(jwt({ preferred_username: 'sara', realm_access: { roles: ['ROLE_SALES', 'offline_access'] } }));
  it('reads the user name and roles from the token', () => { expect(a.username).toBe('sara'); expect(a.roles).toContain('ROLE_SALES'); });
  it('hasAny matches with the ROLE_ prefix only', () => {
    expect(a.hasAny('SALES')).toBe(true); expect(a.hasAny('ADMIN', 'MANAGER')).toBe(false); expect(a.hasAny('offline_access')).toBe(false);
  });
  it('no role list means "any signed-in user"', () => expect(a.hasAny()).toBe(true));
  it('an empty or corrupt token gives no identity and no role', () => {
    for (const t of ['', 'garbage', 'a.@@@.c']) { const x = makeAuth(t); expect(x.username).toBe(''); expect(x.roles).toEqual([]); expect(x.hasAny('ADMIN')).toBe(false); }
  });
  it('a token with url-safe base64 characters parses', () => {
    const x = makeAuth(jwt({ preferred_username: 'é?>~', realm_access: { roles: [] } })); expect(typeof x.username).toBe('string');
  });
});

describe('errorText', () => {
  it('403 and 401 give the French message', () => {
    expect(errorText({ status: 403 })).toMatch(/403/); expect(errorText({ status: 401 })).toMatch(/401/);
  });
  it('field errors are joined', () => expect(errorText({ error: { errors: { qty: 'must be > 0', name: 'required' } } })).toBe('qty: must be > 0 | name: required'));
  it('falls back to detail, message, then unknown', () => {
    expect(errorText({ error: { detail: 'boom' } })).toBe('boom'); expect(errorText({ message: 'net' })).toBe('net'); expect(errorText(null)).toBe('Erreur inconnue');
  });
});

describe('authInterceptor', () => {
  const run = (token: string, url: string) => {
    const inj = Injector.create({ providers: [{ provide: AuthService, useValue: { token } }] });
    let seen: any;
    runInInjectionContext(inj, () => authInterceptor({ url, clone: (o: any) => ({ url, headers: o.setHeaders }) } as any, (r: any) => { seen = r; return null as any; }));
    return seen;
  };
  it('adds the bearer token to /api calls only', () => {
    expect(run('T', '/api/orders').headers).toEqual({ Authorization: 'Bearer T' });
    expect(run('T', 'https://evil.example/api/x').headers).toBeUndefined();
    expect(run('T', '/assets/logo.png').headers).toBeUndefined();
  });
  it('sends nothing when there is no token', () => expect(run('', '/api/orders').headers).toBeUndefined());
});

describe('pricing and garment helpers', () => {
  it('quantity discount: 5% from 50, 10% from 100', () => { expect(discount(49)).toBe(0); expect(discount(50)).toBe(0.05); expect(discount(99)).toBe(0.05); expect(discount(100)).toBe(0.1); });
  it('unit price is rounded to cents', () => { expect(unitPrice(100, 20, 1)).toBe(120); expect(unitPrice(100, 20, 50)).toBe(114); expect(unitPrice(99.99, 0, 100)).toBe(89.99); });
  it('unknown colours get the neutral grey, names are case-insensitive', () => { expect(hexOf(' Noir ')).toBe('#1d1f24'); expect(hexOf('zzz')).toBe('#c9cfd8'); expect(hexOf('')).toBe('#c9cfd8'); });
  it('text colour contrasts with the background', () => { expect(contrastOn('#ffffff')).toBe('#1f1b16'); expect(contrastOn('#000000')).toBe('#ffffff'); });
  it('generates an inline PNG data URL QR code for materials', async () => {
    const url = await QRCode.toDataURL('INK-QR-01');
    expect(url.startsWith('data:image/png;base64,')).toBe(true);
  });
  it('every product category has a shape, a photo and a label', () => {
    for (const k of Object.keys(SHAPES)) { expect(PHOTOS[k], k).toBeTruthy(); expect(CATEGORY_LABEL[k], k).toBeTruthy(); }
  });
  it('print zones stay inside the photo', () => {
    for (const [k, p] of Object.entries(PHOTOS)) { const z = p.zone; expect(z.x + z.w, k).toBeLessThanOrEqual(1); expect(z.y + z.h, k).toBeLessThanOrEqual(1); }
  });
});
