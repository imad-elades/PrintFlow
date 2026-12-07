import { layoutFor, modulesFor, can, docsFor, STAFF_ROLES, MODULES } from '../src/roles';
import { probeState } from '../src/adminUtil';
import { parseWhen } from '../src/planningUtil';
import { inspectionPayload } from '../src/domain';
import { errorText, ApiError } from '../src/api';

describe('role matrix', () => {
  test('every staff role gets messages, alerts, planning, agile', () => { for (const r of STAFF_ROLES) for (const m of ['MESSAGES', 'ALERTS', 'PLANNING', 'AGILE'] as const) expect(can([r], m)).toBe(true); });
  test('customer gets no staff module', () => { expect(modulesFor(['CUSTOMER'])).toEqual([]); expect(layoutFor(['CUSTOMER']).tabs).toEqual([]); });
  test('operator cannot see payments, orders, quality entry or stock moves', () => { const m = modulesFor(['OPERATOR']); for (const x of ['PAYMENTS', 'ORDERS', 'QUALITY', 'STOCK']) expect(m).not.toContain(x); expect(m).toContain('WORKSHOP'); });
  test('warehouse sees stock moves, not payments', () => { const m = modulesFor(['WAREHOUSE']); expect(m).toContain('STOCK'); expect(m).not.toContain('PAYMENTS'); });
  test('quality sees quality entry; maintenance sees maintenance', () => { expect(modulesFor(['QUALITY'])).toContain('QUALITY'); expect(modulesFor(['MAINTENANCE'])).toContain('MAINT'); expect(modulesFor(['MAINTENANCE'])).not.toContain('QUALITY'); });
  test('sales sees payments and orders, not stock moves', () => { const m = modulesFor(['SALES']); expect(m).toEqual(expect.arrayContaining(['ORDERS', 'PAYMENTS'])); expect(m).not.toContain('STOCK'); });
  test('multi-role user gets the union', () => { const m = modulesFor(['OPERATOR', 'WAREHOUSE']); expect(m).toEqual(expect.arrayContaining(['STOCK', 'WORKSHOP'])); });
  test('at most 4 bottom tabs; tabs + more = all allowed, no duplicates', () => { for (const r of STAFF_ROLES) { const { tabs, more } = layoutFor([r]); expect(tabs.length).toBeLessThanOrEqual(4); expect([...tabs, ...more].sort()).toEqual(modulesFor([r]).sort()); expect(new Set([...tabs, ...more]).size).toBe(tabs.length + more.length); } });
  test('admin sees every module', () => { expect(modulesFor(['ADMIN']).length).toBe(Object.keys(MODULES).length); });
  test('documents follow the server rules', () => { expect(docsFor(['WAREHOUSE']).map(d => d.key)).toEqual(['stockpdf', 'stockcsv', 'planning']); expect(docsFor(['MAINTENANCE']).map(d => d.key)).toEqual(['planning']); expect(docsFor(['CUSTOMER'])).toEqual([]); expect(docsFor(['SALES']).map(d => d.key)).toEqual(expect.arrayContaining(['orders', 'quotes'])); });
});
describe('planning date parsing', () => {
  test('valid', () => { expect(parseWhen('2026-12-08 09:30')).toBe(new Date(2026, 11, 8, 9, 30).getTime()); });
  test('invalid', () => { for (const s of ['', '2026-13-01 10:00', '2026-02-30 10:00', '2026-12-08 25:00', 'demain']) expect(parseWhen(s)).toBeNull(); });
});
describe('inspection payload', () => {
  const of = { id: 'o1', orderId: 'c1' };
  test('passes with few defects, fails above 10 %', () => { expect(inspectionPayload(of, 20, 2).result).toBe('PASSED'); expect(inspectionPayload(of, 20, 3).result).toBe('FAILED'); expect(inspectionPayload(of, 20, 0).defects).toBeUndefined(); });
  test('rejects bad input', () => { expect(() => inspectionPayload(null, 5, 0)).toThrow(); expect(() => inspectionPayload(of, 0, 0)).toThrow(); expect(() => inspectionPayload(of, 5, 6)).toThrow(); expect(() => inspectionPayload(of, 5, -1)).toThrow(); });
  test('keeps the order link', () => { expect(inspectionPayload(of, 10, 1).orderId).toBe('c1'); });
});
describe('error texts', () => {
  test('403 is shown as a role refusal', () => { expect(errorText(new ApiError(403, 'x'))).toMatch(/rôle/); });
  test('401 asks to sign in again', () => { expect(errorText(new ApiError(401, 'x'))).toMatch(/Session/); });
  test('network error', () => { expect(errorText(new Error('boom'))).toMatch(/Connexion/); });
  test('only ADMIN gets the Administration module', () => { expect(can(['ADMIN'], 'ADMIN')).toBe(true); for (const r of ['MANAGER','SALES','PRODUCTION_MANAGER','OPERATOR','WAREHOUSE','QUALITY','MAINTENANCE','CUSTOMER']) expect(can([r], 'ADMIN')).toBe(false); });
  test('admin module lives under Plus', () => { expect(layoutFor(['ADMIN']).more).toContain('ADMIN'); });
  test('probeState', () => { expect(probeState(200)).toBe('UP'); expect(probeState(403)).toBe('UP'); expect(probeState(503)).toBe('DOWN'); expect(probeState(0)).toBe('DOWN'); });
});
