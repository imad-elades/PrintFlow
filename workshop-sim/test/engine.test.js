const assert = require('assert'); const E = require('../engine.js'); const cfg = () => JSON.parse(JSON.stringify(require('../workshop.config.json')));
let n = 0; const t = (name, f) => { f(); n++; console.log('ok -', name); };

t('deterministic with the same seed', () => { const a = E.create(cfg()), b = E.create(cfg()); E.run(a, 7200); E.run(b, 7200); assert.deepStrictEqual(E.kpis(a), E.kpis(b)); });
t('different seed differs', () => { const a = E.create(cfg()), b = E.create(cfg(), { seed: 7 }); E.run(a, 7200); E.run(b, 7200); assert.notDeepStrictEqual(E.kpis(a).arrivedPieces, E.kpis(b).arrivedPieces); });
t('piece conservation: arrived = completed + rejected + in the workshop', () => {
  const s = E.create(cfg()); E.run(s, 5 * 3600); const k = E.kpis(s);
  assert.strictEqual(k.arrivedPieces, k.completedPieces + k.rejectedPieces + k.wip);
});
t('capacity: one printer with no input never exceeds its nominal rate', () => {
  const c = cfg(); c.orders.arrivalsPerHour = 0; c.operators.refillDelaySeconds = 1; c.stations.forEach(x => x.rejectRate = 0); c.entry = 'M-DTF-01';
  const s = E.create(c); E.addOrder(s, 1000); E.run(s, 3600);
  const printed = s.stations['M-DTF-01'].counter; assert.ok(printed <= Math.floor(3600 / 32) + 1, 'printed ' + printed); assert.ok(printed > 90);
});
t('dryer works in batches of 10', () => {
  const c = cfg(); c.orders.arrivalsPerHour = 0; const s = E.create(c); s.stations['M-DRY-01'].queue = 25; E.step(s, 1); assert.strictEqual(s.stations['M-DRY-01'].inProc, 10); assert.strictEqual(s.stations['M-DRY-01'].queue, 15);
});
t('operator limit: only N operator stations run at once', () => {
  const c = cfg(); c.orders.arrivalsPerHour = 0; c.operators.count = 1; const s = E.create(c);
  for (const code of ['M-PRESS-01', 'QC-01', 'PACK-01']) s.stations[code].queue = 5;
  E.step(s, 1); const running = ['M-PRESS-01', 'QC-01', 'PACK-01'].filter(x => s.stations[x].status === 'RUNNING').length; assert.strictEqual(running, 1);
});
t('overheat fault sets ERROR, temperature climbs past threshold, clear recovers', () => {
  const c = cfg(); c.orders.arrivalsPerHour = 0; const s = E.create(c); E.addOrder(s, 50); E.run(s, 60);
  E.setFault(s, 'M-DTF-01', 'overheat'); E.run(s, 300); const m = s.stations['M-DTF-01'];
  assert.strictEqual(m.status, 'ERROR'); assert.ok(m.temp > m.spec.overheatC, 'temp ' + m.temp);
  E.setFault(s, 'M-DTF-01', 'clear'); E.run(s, 600); assert.notStrictEqual(m.status, 'ERROR');
});
t('ink starvation stops the printer; refill restarts it', () => {
  const c = cfg(); c.orders.arrivalsPerHour = 0; c.operators.refillDelaySeconds = 0; const s = E.create(c); E.addOrder(s, 100); E.run(s, 30);
  E.setFault(s, 'M-DTF-01', 'ink_low'); E.run(s, 120); const m = s.stations['M-DTF-01']; assert.strictEqual(m.status, 'STOPPED');
  E.refill(s, 'M-DTF-01'); E.run(s, 60); assert.strictEqual(m.status, 'RUNNING');
});
t('stopped machine produces nothing', () => {
  const c = cfg(); c.orders.arrivalsPerHour = 0; c.entry = 'M-DTF-01'; const s = E.create(c); E.addOrder(s, 20); E.setFault(s, 'M-DTF-01', 'stop'); E.run(s, 600); assert.strictEqual(s.stations['M-DTF-01'].counter, 0);
});
t('telemetry: PrintFlow fields, only repo machines, valid statuses', () => {
  const s = E.create(cfg()); E.run(s, 600); const tel = E.telemetry(s);
  assert.deepStrictEqual(tel.map(x => x.code).sort(), ['M-DRY-01', 'M-DTF-01', 'M-DTF-02', 'M-PRESS-01']);
  for (const x of tel) { assert.ok(E.STATUSES.includes(x.status)); for (const k of ['temperature', 'speed', 'counter', 'cycleTimeSeconds']) assert.strictEqual(typeof x[k], 'number'); assert.ok(x.metrics.powerKw >= 0); }
});
t('config validation catches errors', () => {
  const c = cfg(); c.stations[0].cycleSeconds = 0; assert.ok(E.validateConfig(c).length);
  const d = cfg(); d.stations[0].next = 'NOPE'; assert.ok(E.validateConfig(d).some(e => /inconnu/.test(e)));
  const l = cfg(); l.stations[5].next = 'M-DTF-01'; assert.ok(E.validateConfig(l).some(e => /boucle/.test(e)));
  assert.throws(() => E.create(d));
});
t('bottleneck is reported', () => { const c = cfg(); c.stations.find(x => x.code === 'M-PRESS-01').cycleSeconds = 200; const s = E.create(c); E.run(s, 4 * 3600); assert.strictEqual(E.kpis(s).bottleneck, 'M-PRESS-01'); });
t('initial state before step() has finite sensor fields (kw, telemetry at t=0)', () => {
  const s = E.create(cfg());
  for (const m of Object.values(s.stations)) {
    for (const k of ['temp', 'vib', 'kw', 'energy', 'speed']) assert.ok(Number.isFinite(m[k]), m.code + '.' + k + ' not finite');
  }
  const tel = E.telemetry(s); assert.strictEqual(tel.length, 4);
  for (const x of tel) assert.ok(Number.isFinite(x.metrics.powerKw) && x.metrics.powerKw >= 0);
});
console.log(n + ' tests passed');
