import '@angular/compiler';
import { Injector, runInInjectionContext } from '@angular/core';
import { HttpClient, HttpRequest } from '@angular/common/http';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot } from '@angular/router';
import { of, throwError } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { ApiService, authInterceptor, errorText } from '../app/api.service';
import { AuthService } from '../app/auth.service';
import { NAV, routes } from '../app/routes';
import { OrderNewPage } from '../app/pages/order-new.page';
import { PayComponent } from '../app/pages/pay.component';
import { TwinPage } from '../app/pages/twin.page';
import { PowerBiPanel } from '../app/pages/powerbi-panel';

function makeAuth(opts: { loggedIn?: boolean; roles?: string[]; token?: string } = {}) {
  const roles = opts.roles ?? [];
  return {
    loggedIn: opts.loggedIn ?? true,
    token: opts.token ?? 'jwt-demo',
    roles,
    hasAny: (...allowed: string[]) => allowed.some(r => roles.includes(r)),
  } as unknown as AuthService;
}

function makeRouter() {
  return {
    navigate: vi.fn(),
    parseUrl: vi.fn((url: string) => ({ url })),
    createUrlTree: vi.fn((commands: any[]) => ({ tree: commands })),
  } as unknown as Router;
}

describe('ApiService & authInterceptor', () => {
  it('filters null, undefined and empty params in get()', () => {
    const httpMock = {
      get: vi.fn(() => of([])),
      post: vi.fn(() => of({})),
      put: vi.fn(() => of({})),
      delete: vi.fn(() => of({})),
    };
    const inj = Injector.create({
      providers: [{ provide: HttpClient, useValue: httpMock }],
    });
    const api = runInInjectionContext(inj, () => new ApiService());
    api.get('/api/orders', { size: 50, search: '', status: undefined, empty: null, q: 'abc' });

    expect(httpMock.get).toHaveBeenCalledTimes(1);
    const [, options] = httpMock.get.mock.calls[0] as [string, { params: any }];
    expect(options.params.get('size')).toBe('50');
    expect(options.params.get('q')).toBe('abc');
    expect(options.params.has('search')).toBe(false);
    expect(options.params.has('status')).toBe(false);
    expect(options.params.has('empty')).toBe(false);

    api.post('/api/orders', { x: 1 });
    expect(httpMock.post).toHaveBeenCalledWith('/api/orders', { x: 1 });
    api.put('/api/orders/1', { x: 2 });
    expect(httpMock.put).toHaveBeenCalledWith('/api/orders/1', { x: 2 });
    api.delete('/api/orders/1');
    expect(httpMock.delete).toHaveBeenCalledWith('/api/orders/1');
  });

  it('adds bearer header only for /api/ requests when logged in', () => {
    const auth = makeAuth({ token: 'tok-123' });
    const inj = Injector.create({ providers: [{ provide: AuthService, useValue: auth }] });
    const next = vi.fn((r: HttpRequest<any>) => of(r as any));

    runInInjectionContext(inj, () => authInterceptor(new HttpRequest('GET', '/api/orders'), next));
    expect(next.mock.calls[0][0].headers.get('Authorization')).toBe('Bearer tok-123');

    runInInjectionContext(inj, () => authInterceptor(new HttpRequest('GET', 'http://localhost:9080/realms/PRINTFLOW'), next));
    expect(next.mock.calls[1][0].headers.has('Authorization')).toBe(false);
  });

  it('formats errorText from validation maps, detail, and HTTP status codes', () => {
    expect(errorText({ status: 400, error: { errors: { qty: 'min 1' } } })).toBe('qty: min 1');
    expect(errorText({ status: 422, error: { detail: 'Stock insuffisant' } })).toBe('Stock insuffisant');
    expect(errorText({ status: 403, error: {} })).toMatch(/403/);
    expect(errorText({ status: 401, error: {} })).toMatch(/401/);
  });
});

describe('Route guards & role matrix', () => {
  const runGuard = (fn: any, auth: AuthService, router: Router) => {
    const inj = Injector.create({
      providers: [
        { provide: AuthService, useValue: auth },
        { provide: Router, useValue: router },
      ],
    });
    return runInInjectionContext(inj, () => fn({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot));
  };

  it('redirects pure CUSTOMER away from home dashboard to /shop', () => {
    const router = makeRouter();
    const dashRoute = routes.find(r => r.path === '' && (r.canActivate?.length ?? 0) > 0)!;
    const customerHomeGuard = dashRoute.canActivate![0];

    expect(runGuard(customerHomeGuard, makeAuth({ roles: ['CUSTOMER'] }), router)).toEqual({ tree: ['/shop'] });
    expect(runGuard(customerHomeGuard, makeAuth({ roles: ['ADMIN'] }), router)).toBe(true);
  });

  it('enforces roleGuard on protected routes and rejects unauthenticated or wrong-role users', () => {
    const router = makeRouter();
    const prodRoute = routes.find(r => r.path === 'production')!;
    const prodGuard = prodRoute.canActivate![0];

    expect(runGuard(prodGuard, makeAuth({ roles: ['PRODUCTION_MANAGER'] }), router)).toBe(true);
    expect(runGuard(prodGuard, makeAuth({ roles: ['CUSTOMER'] }), router)).toEqual({ tree: ['/no-access'] });
    expect(runGuard(prodGuard, makeAuth({ loggedIn: false, roles: [] }), router)).toBe(false);

    const usersRoute = routes.find(r => r.path === 'users')!;
    expect(runGuard(usersRoute.canActivate![0], makeAuth({ roles: ['ADMIN'] }), router)).toBe(true);
    expect(runGuard(usersRoute.canActivate![0], makeAuth({ roles: ['MANAGER'] }), router)).toEqual({ tree: ['/no-access'] });

    expect(NAV.some(n => n.path === '/orders')).toBe(true);
  });

  it('allows anonymous landing route match only when logged out', () => {
    const router = makeRouter();
    const anonHome = routes.find(r => r.path === '' && (r.canMatch?.length ?? 0) > 0)!;
    const matchFn = anonHome.canMatch![0] as any;
    const injOut = Injector.create({ providers: [{ provide: AuthService, useValue: makeAuth({ loggedIn: false }) }, { provide: Router, useValue: router }] });
    const injIn = Injector.create({ providers: [{ provide: AuthService, useValue: makeAuth({ loggedIn: true }) }, { provide: Router, useValue: router }] });
    expect(runInInjectionContext(injOut, () => matchFn(anonHome, []))).toBe(true);
    expect(runInInjectionContext(injIn, () => matchFn(anonHome, []))).toBe(false);
  });
});

describe('Key components (OrderNewPage, PayComponent, TwinPage, PowerBiPanel)', () => {
  it('OrderNewPage validates step 0 and submits orders', () => {
    const api = { get: vi.fn(() => of([])), post: vi.fn(() => of({ id: 'ord-1' })) };
    const router = makeRouter();
    const inj = Injector.create({
      providers: [
        { provide: ApiService, useValue: api },
        { provide: Router, useValue: router },
      ],
    });
    const comp = runInInjectionContext(inj, () => new OrderNewPage());

    comp.next();
    expect(comp.error()).toBeTruthy();

    comp.customerId = 'cust-1';
    comp.lines = [{ productVariantId: 'var-1', quantity: 5, customizationNotes: 'Logo' }];
    comp.save('order');
    expect(api.post).toHaveBeenCalledWith('/api/orders', expect.objectContaining({
      customerId: 'cust-1',
      items: [{ productVariantId: 'var-1', quantity: 5, customizationNotes: 'Logo' }],
    }));
    expect((router.navigate as any)).toHaveBeenCalledWith(['/orders', 'ord-1']);
  });

  it('OrderNewPage submits quotes and navigates to /quotes', () => {
    const api = { get: vi.fn(() => of([])), post: vi.fn(() => of({ id: 'q-1' })) };
    const router = makeRouter();
    const inj = Injector.create({
      providers: [
        { provide: ApiService, useValue: api },
        { provide: Router, useValue: router },
      ],
    });
    const comp = runInInjectionContext(inj, () => new OrderNewPage());
    comp.customerId = 'cust-1';
    comp.lines = [{ productVariantId: 'var-1', quantity: 2, customizationNotes: '' }];
    comp.save('quote');
    expect(api.post).toHaveBeenCalledWith('/api/quotes', expect.objectContaining({
      customerId: 'cust-1',
      lines: [{ productVariantId: 'var-1', quantity: 2, customizationNotes: null }],
    }));
    expect((router.navigate as any)).toHaveBeenCalledWith(['/quotes']);
  });

  it('PayComponent loads config, creates intent, pays card, and emits paid on SUCCEEDED', () => {
    const api = {
      get: vi.fn(() => of({ mode: 'test', methods: [{ code: 'TEST_CARD', label: 'Carte' }], rib: 'RIB-1' })),
      post: vi.fn((url: string) => {
        if (url === '/api/payments/intents') return of({ id: 'pay-1' });
        return of({ status: 'SUCCEEDED' });
      }),
    };
    const inj = Injector.create({ providers: [{ provide: ApiService, useValue: api }] });
    const comp = runInInjectionContext(inj, () => new PayComponent());
    comp.orderId = 'ord-9';
    comp.amount = 250;
    const paidSpy = vi.fn();
    comp.paid.subscribe(paidSpy);

    comp.ngOnInit();
    expect(comp.mode()).toBe('test');
    comp.pay();
    expect(comp.status()).toBe('SUCCEEDED');
    expect(paidSpy).toHaveBeenCalledTimes(1);
  });

  it('TwinPage loads digital twin state and triggers what-if simulation', () => {
    const sampleState = { machines: [{ id: 'm1', code: 'PRN-01' }], kpis: { running: 1 } };
    const api = {
      get: vi.fn(() => of(sampleState)),
      post: vi.fn(() => of({ projectedUnits: 120, hours: 8 })),
    };
    const auth = makeAuth({ roles: ['PRODUCTION_MANAGER'] });
    const inj = Injector.create({
      providers: [
        { provide: ApiService, useValue: api },
        { provide: AuthService, useValue: auth },
      ],
    });
    const comp = runInInjectionContext(inj, () => new TwinPage());
    expect(comp.canSim).toBe(true);
    comp.load();
    expect(comp.state()).toEqual(sampleState);
    comp.simMachine = 'm1';
    comp.simulate();
    expect(api.post).toHaveBeenCalledWith('/api/twin/simulate', { speedFactor: 1.2, hours: 8, machineId: 'm1' });
    expect(comp.sim()).toEqual({ projectedUnits: 120, hours: 8 });
  });

  it('PowerBiPanel handles disabled embed-config silently and surfaces embed-token errors on show()', async () => {
    const api = {
      get: vi.fn((url: string) =>
        url === '/api/bi/embed-config'
          ? throwError(() => ({ status: 403 }))
          : throwError(() => ({ status: 503, error: { detail: 'Power BI indisponible' } }))),
    };
    const inj = Injector.create({ providers: [{ provide: ApiService, useValue: api }] });
    const comp = runInInjectionContext(inj, () => new PowerBiPanel());
    comp.ngAfterViewInit();
    expect(api.get).toHaveBeenCalledWith('/api/bi/embed-config');
    expect(comp.error()).toBe('');

    await comp.show('exec');
    expect(api.get).toHaveBeenCalledWith('/api/bi/embed-token', { report: 'exec' });
    expect(comp.error()).toBe('Power BI est indisponible pour le moment.');
    comp.ngOnDestroy();
  });
});
