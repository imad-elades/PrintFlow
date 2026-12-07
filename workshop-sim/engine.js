/* PrintFlow workshop simulator engine. Pure and deterministic (seeded). No DOM, no network.
   Model: orders arrive, pieces flow station to station (printer -> dryer batch -> press -> control -> packing).
   Each station has a queue, a cycle time, a batch size, an optional operator need, a reject rate and sensors. */
(function (root) {
  'use strict';
  function rng(seed) { let a = seed >>> 0; return function () { a |= 0; a = a + 0x6D2B79F5 | 0; let t = Math.imul(a ^ a >>> 15, 1 | a); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; }; }
  const STATUSES = ['IDLE', 'RUNNING', 'STOPPED', 'ERROR', 'MAINTENANCE'];

  function validateConfig(c) {
    const errs = [];
    if (!c || !Array.isArray(c.stations) || !c.stations.length) return ['stations manquantes'];
    const codes = new Set(c.stations.map(s => s.code));
    if (codes.size !== c.stations.length) errs.push('codes de poste en double');
    for (const s of c.stations) {
      if (!(s.cycleSeconds > 0)) errs.push(s.code + ': cycleSeconds doit etre > 0');
      if (!(s.batch >= 1)) errs.push(s.code + ': batch doit etre >= 1');
      if (!(s.rejectRate >= 0 && s.rejectRate < 1)) errs.push(s.code + ': rejectRate entre 0 et 1');
      if (s.next && !codes.has(s.next)) errs.push(s.code + ': next inconnu (' + s.next + ')');
    }
    const entries = String(c.entry || '').split(',').map(x => x.trim()).filter(Boolean);
    if (!entries.length || entries.some(e => !codes.has(e))) errs.push('entry invalide');
    // cycle detection
    for (const s of c.stations) { let n = s, k = 0; while (n && k++ <= c.stations.length) n = c.stations.find(x => x.code === n.next); if (k > c.stations.length + 1) errs.push('boucle dans le flux depuis ' + s.code); }
    return errs;
  }

  function create(config, opts) {
    const errs = validateConfig(config); if (errs.length) throw new Error('Config invalide: ' + errs.join('; '));
    const r = rng((opts && opts.seed) || config.seed || 1);
    const amb = (config.sensors && config.sensors.ambientC) || 24;
    const st = {
      t: 0, config, r, orders: [], nextOrder: 1, operatorsTotal: config.operators ? config.operators.count : 99,
      entries: String(config.entry).split(',').map(x => x.trim()), entryIdx: 0,
      completedPieces: 0, rejectedPieces: 0, completedOrders: 0, arrivedPieces: 0, nextArrival: 0, paused: false,
      stations: {}, log: []
    };
    for (const s of config.stations) st.stations[s.code] = {
      code: s.code, spec: s, queue: 0, inProc: 0, progress: 0, status: 'IDLE', forced: null, counter: 0, good: 0, reject: 0,
      temp: s.type === 'MANUAL' ? amb : amb + 6, speed: 0, vib: 0.4, kw: (s.powerKw && s.powerKw[2]) || 0, ink: { C: 90, M: 90, Y: 90, K: 90, W: 90 }, film: 90,
      energy: 0, busyTime: 0, upTime: 0, history: []
    };
    scheduleArrival(st);
    return st;
  }
  function scheduleArrival(st) {
    const o = st.config.orders; if (!o || !(o.arrivalsPerHour > 0)) { st.nextArrival = Infinity; return; }
    st.nextArrival = st.t + (-Math.log(1 - st.r()) * 3600 / o.arrivalsPerHour);
  }
  function addOrder(st, qty) {
    const q = Math.max(1, Math.floor(qty)); const id = 'CMD-' + String(st.nextOrder++).padStart(3, '0');
    st.orders.push({ id, qty: q, done: 0, rejected: 0, createdAt: st.t, finishedAt: null }); st.arrivedPieces += q;
    const e = st.entries[st.entryIdx++ % st.entries.length]; st.stations[e].queue += q; return id;
  }
  function operatorsBusy(st) { let n = 0; for (const s of Object.values(st.stations)) if (s.spec.needsOperator && s.status === 'RUNNING') n++; return n; }
  function emit(st, code, n, rejected) {
    const s = st.stations[code]; s.good += n; s.reject += rejected; s.counter += n + rejected;
    st.rejectedPieces += rejected;
    const nx = s.spec.next;
    if (nx) st.stations[nx].queue += n; else { st.completedPieces += n; settle(st, n); }
  }
  // Orders finish FIFO when enough good pieces left the last station (simple, labelled approximation: rejects are not remade).
  function settle(st, n) {
    let left = n;
    for (const o of st.orders) { if (o.finishedAt !== null) continue; const take = Math.min(left, o.qty - o.done - o.rejected); o.done += take; left -= take; if (o.done + o.rejected >= o.qty) { o.finishedAt = st.t; st.completedOrders++; } if (left <= 0) break; }
  }
  function step(st, dt) {
    if (st.paused) return;
    st.t += dt;
    const cfg = st.config, amb = (cfg.sensors && cfg.sensors.ambientC) || 24;
    while (st.t >= st.nextArrival) { const q = cfg.orders.quantity; addOrder(st, q.min + Math.floor(st.r() * (q.max - q.min + 1))); scheduleArrival(st); }
    for (const s of Object.values(st.stations)) {
      const sp = s.spec, manual = sp.type === 'MANUAL';
      const inkLow = !manual && sp.inkDrainPerPiece > 0 && Math.min(s.ink.C, s.ink.M, s.ink.Y, s.ink.K, s.ink.W) < 5;
      const filmOut = sp.filmDrainPerPiece > 0 && s.film < 2;
      const hot = s.temp >= sp.overheatC;
      // status
      if (s.forced) s.status = s.forced;
      else if (hot) s.status = 'ERROR';
      else if (inkLow || filmOut) { s.status = 'STOPPED'; if (s.starveSince == null) s.starveSince = st.t; const d = cfg.operators && cfg.operators.refillDelaySeconds; if (d > 0 && st.t - s.starveSince >= d) { refill(st, s.code); s.starveSince = null; st.refills = (st.refills || 0) + 1; } }
      else if (s.inProc > 0) s.status = 'RUNNING';
      else s.status = 'IDLE';
      if (!(inkLow || filmOut)) s.starveSince = null;
      const blocked = s.status === 'ERROR' || s.status === 'STOPPED' || s.status === 'MAINTENANCE';
      // start a batch
      if (!blocked && s.inProc === 0 && s.queue > 0) {
        const opOk = !sp.needsOperator || operatorsBusy(st) < st.operatorsTotal;
        if (opOk) { s.inProc = Math.min(sp.batch, s.queue); s.queue -= s.inProc; s.progress = 0; s.status = 'RUNNING'; }
      }
      // progress
      if (s.status === 'RUNNING' && s.inProc > 0) {
        s.progress += dt; s.busyTime += dt;
        if (s.progress >= sp.cycleSeconds) {
          const n = s.inProc; let rej = 0; for (let i = 0; i < n; i++) if (st.r() < sp.rejectRate) rej++;
          s.inProc = 0; s.progress = 0; emit(st, s.code, n - rej, rej);
          if (sp.inkDrainPerPiece > 0) { for (const k of ['C', 'M', 'Y', 'K']) s.ink[k] = Math.max(0, s.ink[k] - sp.inkDrainPerPiece * n * (0.8 + 0.4 * st.r())); s.ink.W = Math.max(0, s.ink.W - sp.inkDrainPerPiece * 1.8 * n); }
          if (sp.filmDrainPerPiece > 0) s.film = Math.max(0, s.film - sp.filmDrainPerPiece * n);
        }
      }
      s.upTime += dt;
      // sensors
      const running = s.status === 'RUNNING';
      const target = s.status === 'ERROR' && s.forcedHeat ? sp.baseTemp + 45 : running ? sp.baseTemp : (s.status === 'MAINTENANCE' || manual ? amb : amb + (sp.baseTemp - amb) * 0.25);
      s.temp += (target - s.temp) * Math.min(1, dt / 40) + (st.r() - 0.5) * 0.4;
      s.vib = Math.max(0, s.vib + ((running ? 1.2 : 0.3) + (s.forcedVib ? 5 : 0) - s.vib) * Math.min(1, dt / 10) + (st.r() - 0.5) * 0.1);
      const pw = sp.powerKw; const kw = running ? pw[0] + (pw[1] - pw[0]) * st.r() : pw[2]; s.kw = kw; s.energy += kw * dt / 3600;
      s.speed = running ? 3600 / sp.cycleSeconds * (sp.batch) : 0;
      if (Math.round(st.t) % 10 === 0 && (!s.history.length || s.history[s.history.length - 1].t !== Math.round(st.t))) { s.history.push({ t: Math.round(st.t), temp: s.temp, q: s.queue }); if (s.history.length > 120) s.history.shift(); }
    }
  }
  function run(st, seconds, dt) { dt = dt || 1; for (let i = 0; i < seconds / dt; i++) step(st, dt); }

  // Actions
  function setFault(st, code, kind) {
    const s = st.stations[code]; if (!s) throw new Error('poste inconnu: ' + code);
    if (kind === 'overheat') { s.forcedHeat = true; s.forced = 'ERROR'; }
    else if (kind === 'stop') s.forced = 'STOPPED';
    else if (kind === 'maintenance') s.forced = 'MAINTENANCE';
    else if (kind === 'vibration') s.forcedVib = true;
    else if (kind === 'ink_low') for (const k of ['C', 'M', 'Y', 'K', 'W']) s.ink[k] = 4;
    else if (kind === 'clear') { s.forced = null; s.forcedHeat = false; s.forcedVib = false; }
    else throw new Error('panne inconnue: ' + kind);
  }
  function refill(st, code) { const s = st.stations[code]; for (const k of Object.keys(s.ink)) s.ink[k] = 95; s.film = 95; }

  function kpis(st) {
    const list = Object.values(st.stations).map(s => ({ code: s.code, util: s.upTime ? s.busyTime / s.upTime : 0, queue: s.queue, status: s.status }));
    const bottleneck = list.slice().sort((a, b) => (b.util + b.queue / 100) - (a.util + a.queue / 100))[0];
    const hours = st.t / 3600;
    const wip = Object.values(st.stations).reduce((n, s) => n + s.queue + s.inProc, 0);
    return { simSeconds: st.t, arrivedPieces: st.arrivedPieces, completedPieces: st.completedPieces, rejectedPieces: st.rejectedPieces, wip,
      completedOrders: st.completedOrders, refills: st.refills || 0, throughputPerHour: hours > 0 ? st.completedPieces / hours : 0, stations: list, bottleneck: bottleneck ? bottleneck.code : null,
      yield: (st.completedPieces + st.rejectedPieces) ? st.completedPieces / (st.completedPieces + st.rejectedPieces) : 1 };
  }
  // Telemetry in the PrintFlow format (same fields as iot-simulator / POST /api/telemetry). MANUAL stations are not PrintFlow machines.
  function telemetry(st) {
    const out = [];
    for (const s of Object.values(st.stations)) {
      if (s.spec.type === 'MANUAL') continue;
      const m = { vibrationMms: +s.vib.toFixed(2), powerKw: +s.kw.toFixed(2), energyKwh: +s.energy.toFixed(3) };
      if (s.spec.inkDrainPerPiece > 0) { m.inkC = +s.ink.C.toFixed(1); m.inkM = +s.ink.M.toFixed(1); m.inkY = +s.ink.Y.toFixed(1); m.inkK = +s.ink.K.toFixed(1); m.inkW = +s.ink.W.toFixed(1); m.film = +s.film.toFixed(1); }
      out.push({ code: s.code, status: s.status, temperature: +s.temp.toFixed(1), speed: +s.speed.toFixed(1), counter: s.counter, cycleTimeSeconds: s.spec.cycleSeconds, metrics: m });
    }
    return out;
  }
  const api = { create, step, run, addOrder, setFault, refill, kpis, telemetry, validateConfig, STATUSES };
  if (typeof module !== 'undefined' && module.exports) module.exports = api; else root.WorkshopEngine = api;
})(typeof self !== 'undefined' ? self : this);
