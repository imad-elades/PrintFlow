import { discount, unitPrice, rolesOf, isStaff, cartTotal, orderPayload, luhn, stepIndex, money, availableOpQty } from '../src/domain';
import { ApiError, errorText } from '../src/api';
const tok = (p: object) => 'x.' + Buffer.from(JSON.stringify(p)).toString('base64').replace(/\+/g, '-').replace(/\//g, '_') + '.y';
describe('pricing', () => {
  test('volume discount tiers', () => { expect(discount(10)).toBe(0); expect(discount(50)).toBe(0.05); expect(discount(100)).toBe(0.1); });
  test('unit price', () => { expect(unitPrice(100, 10, 1)).toBe(110); expect(unitPrice(100, 0, 50)).toBe(95); expect(unitPrice(99.99, 0, 100)).toBe(89.99); });
  test('money format', () => { expect(money(1234.5)).toMatch(/1.234,50 MAD/); expect(money(null)).toMatch(/0,00 MAD/); });
});
describe('roles', () => {
  test('extracts ROLE_ names', () => { expect(rolesOf(tok({ realm_access: { roles: ['ROLE_CUSTOMER', 'offline_access'] } }))).toEqual(['CUSTOMER']); });
  test('garbage token gives no roles', () => { expect(rolesOf('nope')).toEqual([]); });
  test('staff detection', () => { expect(isStaff(['CUSTOMER'])).toBe(false); expect(isStaff(['CUSTOMER', 'SALES'])).toBe(true); });
});
describe('cart', () => {
  const c = [{ variantId: 'a', label: 'A', qty: 3, unit: 10.1, design: { text: 'X', placement: 'poitrine' } }, { variantId: 'b', label: 'B', qty: 1, unit: 5, design: { text: '', placement: 'dos' } }];
  test('total', () => expect(cartTotal(c)).toBe(35.3));
  test('payload', () => { const p = orderPayload(c, null); expect(p.items).toHaveLength(2); expect(p.items[0]).toMatchObject({ productVariantId: 'a', quantity: 3 }); expect(p.items[0].customizationNotes.startsWith('DESIGN ')).toBe(true); });
});
describe('misc', () => {
  test('luhn', () => { expect(luhn('4242 4242 4242 4242')).toBe(true); expect(luhn('4242424242424241')).toBe(false); });
  test('order step', () => { expect(stepIndex('IN_PRODUCTION')).toBe(2); expect(stepIndex('CANCELLED')).toBe(-1); });
  test('availableOpQty defaults to availableQuantity then plannedQuantity (RG11)', () => {
    expect(availableOpQty({ plannedQuantity: 100, availableQuantity: 96 })).toBe(96);
    expect(availableOpQty({ plannedQuantity: 100 })).toBe(100);
    expect(availableOpQty(null)).toBe(0);
  });
  test('errorText surfaces 409 detail cleanly', () => {
    const msg = errorText(new ApiError(409, 'Conflict', { detail: 'RG11: 100 pieces declared but only 96 are available' }));
    expect(msg).toContain('RG11');
  });
});
