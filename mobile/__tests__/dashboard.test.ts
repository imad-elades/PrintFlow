import { dashboardPlan, buildAttention, headline, orderFlow, machineSummary, machineState, ringDash, fmtPct } from '../src/dashboardUtil';

test('each role gets what it needs first', () => {
  expect(dashboardPlan(['MANAGER'])[0]).toBe('attention');
  expect(dashboardPlan(['SALES'])[0]).toBe('orders');
  expect(dashboardPlan(['OPERATOR'])[0]).toBe('machines');
  expect(dashboardPlan(['WAREHOUSE'])[0]).toBe('stock');
  expect(dashboardPlan(['QUALITY'])[0]).toBe('quality');
  expect(dashboardPlan(['CUSTOMER'])).toEqual([]);
});
test('multi-role is a union without duplicates, driven by the highest role', () => {
  const p = dashboardPlan(['WAREHOUSE', 'MANAGER']); expect(p[0]).toBe('attention'); expect(new Set(p).size).toBe(p.length); expect(p).toContain('stock');
});
test('attention: nothing wrong gives a calm headline', () => {
  const a = buildAttention({ late: [], alerts: [], q: { rejectRate: 0.02 }, machines: [{ status: 'RUNNING' }] }); expect(a).toEqual([]); expect(headline(a)).toMatch(/Rien d/);
});
test('attention: worst first, plural, details', () => {
  const a = buildAttention({ late: [{ reference: 'OF-1' }, { reference: 'OF-2' }], alerts: [{ name: 'Film DTF' }], q: { rejectRate: 0.08 }, pareto: [{ type: 'Décalage' }], machines: [{ name: 'Presse', status: 'ERROR' }, { name: 'DTF', status: 'RUNNING', stale: true }] });
  expect(a.map(x => x.key)).toEqual(['late', 'machines', 'reject', 'stock', 'offline']);
  expect(a[0]).toMatchObject({ tone: 'bad', count: 2, detail: 'OF-1 · OF-2' }); expect(a[0].title).toMatch(/ordres/);
  expect(a[2].count).toBe(8); expect(headline(a)).toBe('5 points demandent votre attention, dont 2 urgents.');
});
test('late count falls back to production stats', () => { expect(buildAttention({ p: { late: 1 } })[0].count).toBe(1); });
test('order flow keeps workflow order and shares add up to 1, ignores cancelled', () => {
  const f = orderFlow({ DELIVERED: 6, DRAFT: 2, IN_PRODUCTION: 2, CANCELLED: 9 });
  expect(f.total).toBe(10); expect(f.segs.map(s => s.key)).toEqual(['DRAFT', 'IN_PRODUCTION', 'DELIVERED']);
  expect(f.segs.reduce((a, s) => a + s.share, 0)).toBeCloseTo(1); expect(orderFlow(null)).toEqual({ total: 0, segs: [] });
});
test('machines: offline machines are not counted as running or alarmed', () => {
  const ms = [{ status: 'RUNNING' }, { status: 'RUNNING', stale: true }, { status: 'ERROR' }, { status: 'IDLE' }];
  expect(machineSummary(ms)).toEqual({ total: 4, running: 1, alarms: 1, offline: 1 });
  expect(ms.map(machineState)).toEqual(['running', 'offline', 'alarm', 'idle']); expect(machineSummary(null).total).toBe(0);
});
test('ring geometry is clamped and safe', () => {
  expect(ringDash(0.5, 10).filled).toBeCloseTo(Math.PI * 10); expect(ringDash(2, 10).filled).toBeCloseTo(ringDash(1, 10).circumference); expect(ringDash(NaN, 10).filled).toBe(0);
  expect(fmtPct(0.955)).toBe('95,5 %');
});
