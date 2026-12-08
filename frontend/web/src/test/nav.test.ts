import '@angular/compiler';
import { describe, it, expect } from 'vitest';
import { NAV } from '../app/routes';

const visibleFor = (...roles: string[]) => NAV.filter(n => n.roles.some(r => roles.includes(r))).map(n => n.path);

describe('sidebar menu by role', () => {
  it('ADMIN does not see "Mes commandes" but keeps the shop and the staff menu', () => {
    const v = visibleFor('ADMIN');
    expect(v).not.toContain('/my-orders');
    expect(v).toContain('/shop'); expect(v).toContain('/orders');
  });
  it('CUSTOMER still sees "Mes commandes"', () => { expect(visibleFor('CUSTOMER')).toContain('/my-orders'); });
});
