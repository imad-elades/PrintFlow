/* 3D shop-floor scene for the digital twin (three.js, loaded on demand by the page). Everything animated here is driven by the telemetry of /api/twin/state. */
import { STATUS_FR } from './machine-panel.component';

export const COLOR: Record<string, number> = { RUNNING: 0x2f9e6b, IDLE: 0x9a9388, STOPPED: 0xd9a21b, ERROR: 0xc23a3a, MAINTENANCE: 0x3a7bc2 };
const ZONES: [string, string, number][] = [['IMPRESSION', 'Impression', 0xe6d9c8], ['PRESSE', 'Pressage', 0xe3cfc0], ['SECHAGE', 'Séchage', 0xdcdccb], ['FINITION', 'Finition', 0xd9d4e0], ['STOCK', 'Stock', 0xd3dccd]];
const ZX: Record<string, number> = { IMPRESSION: -8.8, PRESSE: -4.4, SECHAGE: 0, FINITION: 4.4, STOCK: 8.8 };
const INK_COL = [0x00a6d6, 0xd6247f, 0xf2c500, 0x26221d, 0xf2efe8];
const INK_KEY = ['inkC', 'inkM', 'inkY', 'inkK', 'inkW'];
const TEE_COL = ['#f4f1ea', '#2b3a55', '#b4232c', '#2e6b4f'];

export class TwinScene {
  private T: any; private scene: any; private renderer: any; private camera: any; private controls: any; private raf = 0; private ro?: ResizeObserver;
  private machines = new Map<string, any>(); private pieces: any[] = []; private path: any[] = []; private flowSpeed = 0; private focus: any; private ray: any; private ptr: any;
  private teeTex: { blank: any[]; printed: any[] } = { blank: [], printed: [] };
  private selected = ''; private dt = 0;
  onSelect: (id: string) => void = () => {};

  constructor(T: any, OrbitControls: any, private host: HTMLElement) {
    this.T = T;
    this.renderer = new T.WebGLRenderer({ antialias: true, alpha: true }); this.renderer.setPixelRatio(Math.min(devicePixelRatio, 1.5));
    host.insertBefore(this.renderer.domElement, host.firstChild);
    this.scene = new T.Scene(); this.camera = new T.PerspectiveCamera(40, 1, 0.1, 100); this.camera.position.set(0, 9, 11);
    this.controls = new OrbitControls(this.camera, this.renderer.domElement); this.controls.enableDamping = true; this.controls.target.set(0, 0.4, 0); this.controls.maxPolarAngle = Math.PI / 2.15;
    this.focus = new T.Vector3(0, 0.4, 0); this.ray = new T.Raycaster(); this.ptr = new T.Vector2();
    this.scene.add(new T.HemisphereLight(0xffffff, 0xc9c2b4, 0.95)); const sun = new T.DirectionalLight(0xffffff, 0.9); sun.position.set(6, 12, 8); this.scene.add(sun);
    this.makeTees(); this.buildFloor();
    const fit = () => { const w = host.clientWidth, h = host.clientHeight; this.renderer.setSize(w, h, false); this.camera.aspect = w / h; this.camera.position.setLength(w / h < 0.8 ? 13 : Math.max(18, 26 / (0.728 * (w / h)))); this.camera.updateProjectionMatrix(); };
    fit(); this.ro = new ResizeObserver(fit); this.ro.observe(host);
    const el = this.renderer.domElement; let down = [0, 0];
    el.addEventListener('pointerdown', (e: PointerEvent) => { down = [e.clientX, e.clientY]; });
    el.addEventListener('pointerup', (e: PointerEvent) => { if (Math.hypot(e.clientX - down[0], e.clientY - down[1]) < 5) this.pick(e); });
    let last = performance.now();
    const loop = () => { this.raf = requestAnimationFrame(loop); const now = performance.now(), dt = Math.min((now - last) / 1000, 0.1); last = now; this.animate(now / 1000, dt);
      this.controls.target.lerp(this.focus, 0.06); this.controls.update(); this.renderer.render(this.scene, this.camera); };
    loop();
  }

  dispose() {
    cancelAnimationFrame(this.raf); this.ro?.disconnect();
    // Free GPU memory: geometries, materials and their textures (renderer.dispose alone leaves them allocated).
    this.scene.traverse((o: any) => {
      o.geometry?.dispose?.();
      const mats = Array.isArray(o.material) ? o.material : o.material ? [o.material] : [];
      for (const m of mats) { for (const v of Object.values(m)) (v as any)?.isTexture && (v as any).dispose(); m.dispose?.(); }
    });
    this.renderer.dispose();
  }

  private pick(e: PointerEvent) {
    const r = this.renderer.domElement.getBoundingClientRect(); this.ptr.set(((e.clientX - r.left) / r.width) * 2 - 1, -((e.clientY - r.top) / r.height) * 2 + 1);
    this.ray.setFromCamera(this.ptr, this.camera);
    const hits = this.ray.intersectObjects([...this.machines.values()], true);
    for (const h of hits) { let o = h.object; while (o && !o.userData.machineId) o = o.parent; if (o) { this.onSelect(o.userData.machineId); return; } }
  }

  // ---------- helpers
  private std(c: number, extra: any = {}) { return new this.T.MeshStandardMaterial({ color: c, roughness: 0.65, metalness: 0.15, ...extra }); }
  private box(p: any, w: number, h: number, d: number, mat: any, x: number, y: number, z: number) { const o = new this.T.Mesh(new this.T.BoxGeometry(w, h, d), mat); o.position.set(x, y, z); p.add(o); return o; }
  private cyl(p: any, r: number, h: number, mat: any, x: number, y: number, z: number, rot = '') { const o = new this.T.Mesh(new this.T.CylinderGeometry(r, r, h, 20), mat); o.position.set(x, y, z); if (rot === 'x') o.rotation.z = Math.PI / 2; if (rot === 'z') o.rotation.x = Math.PI / 2; p.add(o); return o; }
  private canvasTex(w: number, h: number) { const cv = document.createElement('canvas'); cv.width = w; cv.height = h; const tex = new this.T.CanvasTexture(cv); tex.colorSpace = this.T.SRGBColorSpace; return { cv, cx: cv.getContext('2d')!, tex }; }

  private label(text: string, w: number, h: number, size: number, bg: string | null, fg: string) {
    const T = this.T; const cv = document.createElement('canvas'); cv.width = Math.round(w * 128); cv.height = Math.round(h * 128); const cx = cv.getContext('2d')!;
    if (bg) { cx.fillStyle = bg; cx.beginPath(); cx.roundRect(0, 0, cv.width, cv.height, 14); cx.fill(); }
    cx.fillStyle = fg; cx.font = `600 ${size}px Inter, sans-serif`; cx.textAlign = 'center'; cx.textBaseline = 'middle';
    text.split('\n').forEach((l, k, a) => cx.fillText(l, cv.width / 2, cv.height / 2 + (k - (a.length - 1) / 2) * size * 1.15));
    const spr = new T.Sprite(new T.SpriteMaterial({ map: new T.CanvasTexture(cv), transparent: true, depthTest: false })); spr.scale.set(w, h, 1); spr.renderOrder = 10; spr.userData.cv = cv; return spr;
  }

  private makeTees() {
    const draw = (col: string, printed: boolean) => { const { cx, tex } = this.canvasTex(64, 64); cx.fillStyle = col; cx.strokeStyle = 'rgba(0,0,0,.35)'; cx.lineWidth = 2; cx.beginPath();
      cx.moveTo(18, 8); cx.lineTo(26, 8); cx.quadraticCurveTo(32, 15, 38, 8); cx.lineTo(46, 8); cx.lineTo(60, 22); cx.lineTo(52, 30); cx.lineTo(47, 26); cx.lineTo(47, 58); cx.lineTo(17, 58); cx.lineTo(17, 26); cx.lineTo(12, 30); cx.lineTo(4, 22); cx.closePath(); cx.fill(); cx.stroke();
      if (printed) { cx.fillStyle = col === '#f4f1ea' ? '#c23a3a' : '#f2c500'; cx.beginPath(); cx.arc(32, 34, 8, 0, 7); cx.fill(); cx.fillStyle = col === '#f4f1ea' ? '#2457c5' : '#fff'; cx.fillRect(26, 31, 12, 3); }
      tex.needsUpdate = true; return tex; };
    TEE_COL.forEach(c => { this.teeTex.blank.push(draw(c, false)); this.teeTex.printed.push(draw(c, true)); });
  }

  private buildFloor() {
    const T = this.T; const S = (c: number) => this.std(c);
    this.box(this.scene, 22.4, 0.2, 7.6, S(0x3b352d), 0, -0.11, 0);
    ZONES.forEach(([, name, col], n) => {
      const x = -8.8 + n * 4.4; this.box(this.scene, 4.2, 0.06, 7.2, S(col), x, 0, 0);
      const l = this.label(`${n + 1}. ${name}`, 3.2, 0.7, 40, 'rgba(31,27,22,.88)', '#fffdf9'); l.position.set(x, 0.25, 3.0); l.scale.set(2.8, 0.62, 1); this.scene.add(l);
      if (n) this.box(this.scene, 0.06, 0.02, 7.2, new T.MeshBasicMaterial({ color: 0xe0b020 }), x - 2.2, 0.04, 0);   // safety line between zones
    });
    // finition: packing table, scale and a stack of folded tees
    const fx = ZX['FINITION']; const tbl = this.box(this.scene, 2.6, 0.7, 1.3, S(0xb9a98f), fx, 0.38, -0.4);
    this.box(this.scene, 2.6, 0.05, 1.3, S(0x6b6258), fx, 0.75, -0.4);
    for (let i = 0; i < 5; i++) this.box(this.scene, 0.8, 0.07, 0.6, S(TEE_COL[i % 4] === '#f4f1ea' ? 0xfffdf9 : parseInt(TEE_COL[i % 4].slice(1), 16)), fx - 0.6, 0.82 + i * 0.075, -0.4);
    this.box(this.scene, 0.55, 0.12, 0.45, S(0x2b2722), fx + 0.5, 0.84, -0.3);                          // label scale base
    this.box(this.scene, 0.4, 0.04, 0.3, S(0xd8e6d8), fx + 0.5, 0.92, -0.3);                           // scale plate
    this.cyl(this.scene, 0.05, 1.2, S(0x2b2722), fx + 1.0, 1.35, -0.8); this.box(this.scene, 0.5, 0.08, 0.3, S(0x2b2722), fx + 0.8, 1.9, -0.8);   // lamp arm
    this.box(this.scene, 2.6, 0.12, 0.5, S(0x8a8174), fx, 0.2, 1.6);                                    // output cart
    void tbl;
    // stock: pallet racks with labelled boxes
    const sx = ZX['STOCK'];
    for (const dz of [-1.6, 0.9]) {
      const rack = new T.Group();
      for (const px of [-1.4, 1.4]) for (const pz of [-0.3, 0.3]) this.box(rack, 0.08, 2.2, 0.08, S(0x2457c5), px, 1.1, pz);
      for (let lv = 0; lv < 3; lv++) { this.box(rack, 2.9, 0.06, 0.7, S(0xe08a1e), 0, 0.4 + lv * 0.8, 0);
        for (let b = 0; b < 3; b++) this.box(rack, 0.7, 0.4, 0.5, S([0xc9a77c, 0xb98f5f, 0xd8bb94][(b + lv) % 3]), -0.9 + b * 0.9, 0.65 + lv * 0.8, 0); }
      rack.position.set(sx, 0, dz); this.scene.add(rack);
    }
    // flow path along zone centres and the garments that travel on it
    this.path = ZONES.map((_, n) => new T.Vector3(-8.8 + n * 4.4, 0.55, 0.2));
    const line = new T.Line(new T.BufferGeometry().setFromPoints(this.path), new T.LineDashedMaterial({ color: 0x8a8174, dashSize: 0.25, gapSize: 0.18 })); line.computeLineDistances(); line.position.y = -0.3; this.scene.add(line);
    const pg = new T.PlaneGeometry(0.5, 0.5); pg.rotateX(-Math.PI / 2);
    for (let i = 0; i < 14; i++) { const m = new T.Mesh(pg, new T.MeshBasicMaterial({ map: this.teeTex.blank[i % 4], transparent: true, side: T.DoubleSide })); m.userData.u = i / 14; m.userData.ci = i % 4; this.pieces.push(m); this.scene.add(m); }
  }

  // ---------- machines
  private tower(g: any, x: number, y: number, z: number) {
    const u = g.userData; this.cyl(g, 0.03, 0.5, this.std(0x2b2722), x, y + 0.25, z);
    u.lamps = [0xc23a3a, 0xd9a21b, 0x2f9e6b].map((c, i) => { const m = new this.T.MeshStandardMaterial({ color: c, emissive: 0x000000, emissiveIntensity: 1 }); const o = new this.T.Mesh(new this.T.CylinderGeometry(0.075, 0.075, 0.1, 14), m); o.position.set(x, y + 0.56 + (2 - i) * 0.11, z); g.add(o); u.lampCol = (u.lampCol ?? []).concat(c); return m; });
  }
  private screen(g: any, w: number, h: number, x: number, y: number, z: number, rotX: number) {
    const s = this.canvasTex(256, Math.round(256 * h / w)); const o = new this.T.Mesh(new this.T.PlaneGeometry(w, h), new this.T.MeshBasicMaterial({ map: s.tex })); o.position.set(x, y, z); o.rotation.x = rotX; g.add(o); g.userData.screen = s; return o;
  }
  private smoke(g: any, x: number, y: number, z: number, n = 26, spread = 0.18, height = 1.3) {
    const T = this.T; const pos = new Float32Array(n * 3); const seed: number[] = [];
    for (let i = 0; i < n; i++) { seed.push(Math.random()); pos[i * 3] = x; pos[i * 3 + 1] = y; pos[i * 3 + 2] = z; }
    const geo = new T.BufferGeometry(); geo.setAttribute('position', new T.BufferAttribute(pos, 3));
    const pts = new T.Points(geo, new T.PointsMaterial({ color: 0xffffff, size: 0.2, transparent: true, opacity: 0.35, depthWrite: false })); pts.frustumCulled = false; g.add(pts);
    return { pts, seed, x, y, z, spread, height, n };
  }

  private makeMachine(m: any) {
    const T = this.T; const g = new T.Group(); const u = g.userData; u.machineId = m.id; u.type = m.type;
    const body = this.std(0xcfc9be), dark = this.std(0x2b2722), steel = this.std(0x9aa3ad, { metalness: 0.6, roughness: 0.35 }), white = this.std(0xfffdf9);
    u.status = new T.MeshStandardMaterial({ color: 0x9a9388, emissive: 0x000000 });
    const sh = new T.Mesh(new T.PlaneGeometry(3.6, 2.4), new T.MeshBasicMaterial({ color: 0x000000, transparent: true, opacity: 0.12 })); sh.rotation.x = -Math.PI / 2; sh.position.y = 0.04; g.add(sh);
    if (m.type === 'PRESS') {
      this.box(g, 2.4, 0.5, 1.9, body, 0, 0.28, 0); this.box(g, 1.7, 0.1, 1.35, this.std(0x3a3a3a), 0, 0.58, 0.05);                                   // bed + silicone lower platen
      for (const px of [-1.05, 1.05]) this.box(g, 0.2, 2.2, 0.25, steel, px, 1.35, -0.75);                                                               // columns
      this.box(g, 2.4, 0.4, 0.8, dark, 0, 2.45, -0.5);                                                                                                   // head
      u.rods = [-0.55, 0.55].map(px => { this.cyl(g, 0.15, 0.55, steel, px, 2.1, -0.15); return this.cyl(g, 0.045, 1, white, px, 1.6, -0.15); });         // pneumatic cylinders + piston rods
      const pl = new T.Group(); this.box(pl, 1.7, 0.1, 1.35, this.std(0xb8b2a6, { metalness: 0.7 }), 0, 0.1, 0);
      const heat = new T.MeshStandardMaterial({ color: 0x8a4a2a, emissive: 0xff5a10, emissiveIntensity: 0 }); this.box(pl, 1.7, 0.1, 1.35, heat, 0, -0.01, 0); u.heat = heat;
      pl.position.set(0, 1.4, 0.05); g.add(pl); u.platen = pl;
      this.box(g, 0.55, 0.9, 0.45, body, 1.55, 0.5, 0.6); this.box(g, 0.5, 0.1, 0.4, dark, 1.55, 1.0, 0.6);                                               // control box
      const d = this.canvasTex(128, 128); const dial = new T.Mesh(new T.CircleGeometry(0.17, 28), new T.MeshBasicMaterial({ map: d.tex })); dial.position.set(1.55, 0.75, 0.84); g.add(dial); u.dial = d;   // pressure gauge
      this.screen(g, 0.4, 0.22, 1.55, 0.52, 0.84, 0);
      this.cyl(g, 0.08, 0.5, dark, -1.3, 0.55, 0.6); u.steam = this.smoke(g, 0, 0.75, 0.05, 20, 0.7, 0.8);
      this.tower(g, -1.1, 2.6, -0.5);
    } else if (m.type === 'DRYER') {
      this.box(g, 3.4, 1.1, 1.6, body, 0, 0.95, 0);                                                                                                       // tunnel
      for (const sx of [-1.72, 1.72]) this.box(g, 0.06, 0.62, 1.1, dark, sx, 0.78, 0);                                                                     // entry / exit openings
      for (const sx of [-1.55, 1.55]) for (const sz of [-0.7, 0.7]) this.box(g, 0.1, 0.4, 0.1, steel, sx, 0.2, sz);                                       // legs
      u.beltTab = this.box(g, 4.5, 0.03, 1.0, this.std(0x3a3a3a), 0, 0.45, 0);                                                                           // conveyor
      u.slats = []; const N = 30; for (let i = 0; i < N; i++) { const s = this.box(g, 0.07, 0.04, 1.0, this.std(i % 2 ? 0x555 : 0x666), 0, 0.48, 0); u.slats.push(s); }
      const glow = new T.MeshStandardMaterial({ color: 0x3a2418, emissive: 0xff6a10, emissiveIntensity: 0 }); this.box(g, 1.6, 0.4, 0.04, glow, 0.2, 1.0, 0.81); u.heat = glow;  // inspection window
      u.fans = [-1.0, 0, 1.0].map(fx => { this.cyl(g, 0.3, 0.14, steel, fx, 1.57, 0); const f = new T.Group(); for (let k = 0; k < 4; k++) { const b = this.box(f, 0.5, 0.02, 0.1, dark, 0, 0, 0); b.rotation.y = k * Math.PI / 2; } f.position.set(fx, 1.66, 0); g.add(f); return f; });
      this.cyl(g, 0.17, 0.9, steel, 1.45, 1.85, -0.5); u.smoke = this.smoke(g, 1.45, 2.3, -0.5, 30, 0.2, 1.6);
      this.box(g, 0.5, 0.6, 0.3, body, -1.1, 1.0, 0.95); this.screen(g, 0.4, 0.22, -1.1, 1.1, 1.11, 0);
      this.tower(g, -1.55, 1.5, -0.6);
    } else {   // DTF printer
      this.box(g, 2.9, 0.65, 1.5, body, 0, 0.38, 0); for (const sx of [-1.3, 1.3]) for (const sz of [-0.6, 0.6]) this.box(g, 0.14, 0.08, 0.14, dark, sx, 0.04, sz);
      this.box(g, 0.22, 0.65, 1.5, body, -1.34, 1.02, 0); this.box(g, 0.22, 0.65, 1.5, body, 1.34, 1.02, 0); this.box(g, 2.9, 0.65, 0.12, body, 0, 1.02, -0.69);   // print bay walls
      this.box(g, 2.9, 0.04, 1.5, new T.MeshStandardMaterial({ color: 0x1b2430, transparent: true, opacity: 0.45, roughness: 0.1 }), 0, 1.36, 0);                    // smoked lid
      this.box(g, 2.9, 0.05, 0.05, u.status, 0, 0.74, 0.76);                                                                                              // status strip
      this.cyl(g, 0.03, 2.5, steel, 0, 1.05, -0.1, 'x'); this.cyl(g, 0.03, 2.5, steel, 0, 1.0, 0.18, 'x');                                                // carriage rails
      const car = new T.Group(); this.box(car, 0.4, 0.2, 0.34, dark, 0, 0.0, 0); this.box(car, 0.34, 0.07, 0.26, this.std(0x88b6e8), 0, -0.13, 0); this.box(car, 0.12, 0.05, 0.05, this.std(0xe0b020), 0.12, 0.12, 0.2);
      car.position.set(0, 1.12, 0.04); g.add(car); u.carriage = car;
      u.tanks = INK_COL.map((c, i) => { const x = -0.95 + i * 0.47; const shell = new T.Mesh(new T.CylinderGeometry(0.1, 0.1, 0.4, 14), new T.MeshStandardMaterial({ color: 0xffffff, transparent: true, opacity: 0.25 })); shell.position.set(x, 1.62, -0.56); g.add(shell);
        const liq = new T.Mesh(new T.CylinderGeometry(0.085, 0.085, 0.38, 14), new T.MeshStandardMaterial({ color: c })); liq.position.set(x, 1.62, -0.56); g.add(liq); return liq; });
      const roll = new T.Group(); const core = this.cyl(roll, 0.28, 2.6, this.std(0xd8d4cc, { transparent: true, opacity: 0.92 }), 0, 0, 0, 'x'); u.roll = roll; u.rollCore = core;
      roll.position.set(0, 1.05, -1.0); g.add(roll); for (const sx of [-1.4, 1.4]) this.box(g, 0.08, 0.7, 0.08, steel, sx, 0.8, -1.0);
      const film = this.canvasTex(64, 128); film.cx.fillStyle = '#f3f6fa'; film.cx.fillRect(0, 0, 64, 128); for (let r = 0; r < 4; r++) { film.cx.fillStyle = ['#00a6d6', '#d6247f', '#f2c500', '#2b2722'][r]; film.cx.fillRect(6 + r * 14, 12, 10, 100); } film.tex.wrapT = T.RepeatWrapping; film.tex.needsUpdate = true; u.filmTex = film.tex;
      const sheet = new T.Mesh(new T.PlaneGeometry(2.4, 2.0), new T.MeshBasicMaterial({ map: film.tex, side: T.DoubleSide })); sheet.position.set(0, 0.86, 0.1); sheet.rotation.x = -Math.PI / 2 + 0.38; g.add(sheet);   // film path under the carriage and out over the tray
      this.box(g, 2.4, 0.05, 0.5, white, 0, 0.5, 1.25);
      this.box(g, 0.55, 0.45, 0.35, body, 1.0, 0.95, 0.9); this.screen(g, 0.44, 0.26, 1.0, 1.0, 1.085, -0.15);
      this.tower(g, -1.3, 1.4, -0.6);
    }
    const sensor = this.label('', 2.2, 0.95, 30, 'rgba(255,253,249,.96)', '#1f1b16'); sensor.position.set(0, 3.5, 0); sensor.scale.set(2.05, 0.9, 1); g.add(sensor); u.sensor = sensor;
    const ring = this.box(g, 0.01, 0.01, 0.01, new T.MeshBasicMaterial({ color: 0xc23a3a, transparent: true, opacity: 0 }), 0, 0.12, 0); ring.geometry = new T.TorusGeometry(1.8, 0.07, 8, 40); ring.rotation.x = Math.PI / 2; u.ring = ring;
    return g;
  }

  private paintSensor(spr: any, m: any) {
    const cv: HTMLCanvasElement = spr.userData.cv; const cx = cv.getContext('2d')!; const col = '#' + (COLOR[m.status] ?? 0x9a9388).toString(16).padStart(6, '0');
    cx.clearRect(0, 0, cv.width, cv.height); cx.fillStyle = 'rgba(255,253,249,.96)'; cx.beginPath(); cx.roundRect(0, 0, cv.width, cv.height, 14); cx.fill();
    cx.fillStyle = col; cx.fillRect(0, 0, 12, cv.height);
    cx.textAlign = 'left'; cx.textBaseline = 'middle'; cx.fillStyle = '#1f1b16'; cx.font = '700 30px Inter, sans-serif'; cx.fillText(m.code, 28, 34);
    cx.font = '600 26px Inter, sans-serif'; cx.fillStyle = col; cx.fillText(STATUS_FR[m.status] ?? m.status, 28, 74);
    cx.fillStyle = '#1f1b16'; cx.fillText(m.temperature != null ? `${m.temperature} °C` : '– °C', 28, 112);
    cx.textAlign = 'right'; cx.fillStyle = '#6b6258'; cx.font = '500 22px Inter, sans-serif'; cx.fillText(`${m.unitsPerHour} p/h`, cv.width - 14, 112);
    (spr.material.map as any).needsUpdate = true;
  }

  private paintScreen(g: any, m: any) {
    const s = g.userData.screen; if (!s) return; const { cx, cv, tex } = s; const col = '#' + (COLOR[m.status] ?? 0x9a9388).toString(16).padStart(6, '0');
    cx.fillStyle = '#0d1b2a'; cx.fillRect(0, 0, cv.width, cv.height); cx.fillStyle = col; cx.fillRect(0, 0, cv.width, 8);
    cx.fillStyle = '#e8f1ff'; cx.font = '700 26px monospace'; cx.textBaseline = 'top'; cx.textAlign = 'left'; cx.fillText(m.code, 10, 16);
    cx.fillStyle = col; cx.fillText((STATUS_FR[m.status] ?? m.status).toUpperCase(), 10, 46);
    cx.fillStyle = '#7fe3a8'; cx.font = '700 34px monospace'; cx.fillText(m.temperature != null ? `${m.temperature}°C` : '--', 10, 78);
    cx.fillStyle = '#9db4d3'; cx.font = '600 20px monospace'; cx.fillText(`cycles ${m.counter ?? '-'}`, 10, 120); if (cv.height > 140) cx.fillText(`${m.unitsPerHour} p/h`, 10, 146);
    tex.needsUpdate = true;
  }

  private paintDial(g: any, bar: number | null) {
    const d = g.userData.dial; if (!d) return; const { cx, tex } = d; const c = 64; cx.clearRect(0, 0, 128, 128); cx.fillStyle = '#fffdf9'; cx.beginPath(); cx.arc(c, c, 62, 0, 7); cx.fill(); cx.strokeStyle = '#2b2722'; cx.lineWidth = 5; cx.stroke();
    cx.strokeStyle = '#2f9e6b'; cx.lineWidth = 7; cx.beginPath(); cx.arc(c, c, 48, Math.PI * (0.75 + 1.5 * 4 / 8), Math.PI * (0.75 + 1.5 * 6 / 8)); cx.stroke();
    cx.strokeStyle = '#2b2722'; cx.lineWidth = 2; for (let i = 0; i <= 8; i++) { const a = Math.PI * (0.75 + 1.5 * i / 8); cx.beginPath(); cx.moveTo(c + 52 * Math.cos(a), c + 52 * Math.sin(a)); cx.lineTo(c + 60 * Math.cos(a), c + 60 * Math.sin(a)); cx.stroke(); }
    const a = Math.PI * (0.75 + 1.5 * Math.max(0, Math.min(8, bar ?? 0)) / 8); cx.strokeStyle = '#c23a3a'; cx.lineWidth = 4; cx.beginPath(); cx.moveTo(c, c); cx.lineTo(c + 44 * Math.cos(a), c + 44 * Math.sin(a)); cx.stroke();
    cx.fillStyle = '#2b2722'; cx.font = '600 16px sans-serif'; cx.textAlign = 'center'; cx.fillText('bar', c, 100); tex.needsUpdate = true;
  }

  private animateSmoke(s: any, t: number, on: boolean) {
    if (!s) return; const a = s.pts.geometry.attributes.position; s.pts.material.opacity = on ? 0.38 : 0.0;
    for (let i = 0; i < s.n; i++) { const k = (t * 0.35 + s.seed[i]) % 1; a.setXYZ(i, s.x + Math.sin(t + i * 2.1) * s.spread * k, s.y + k * s.height, s.z + Math.cos(t * 0.8 + i) * s.spread * k); }
    a.needsUpdate = true; s.pts.material.size = 0.14 + 0.1 * Math.sin(t) ** 2;
  }

  private animate(t: number, dt: number) {
    this.machines.forEach(g => {
      const u = g.userData; const run = u.running; const spd = (u.speed ?? 1) || 1;
      if (u.platen) { const ph = (t * 0.25 * spd) % 1; const down = ph < 0.55 ? Math.sin(Math.min(1, ph / 0.2) * Math.PI / 2) : ph < 0.7 ? 1 : 1 - Math.sin((ph - 0.7) / 0.3 * Math.PI / 2);
        const y = run ? 1.4 - 0.75 * Math.max(0, Math.min(1, down)) : 1.4; u.platen.position.y = y;
        u.rods.forEach((r: any) => { r.scale.y = 1.9 - y + 0.2; r.position.y = (2.35 + y) / 2 - 0.1; }); }
      if (u.heat) u.heat.emissiveIntensity = u.heatLevel * (0.8 + 0.2 * Math.sin(t * 3));
      if (u.steam) this.animateSmoke(u.steam, t, run && u.platen.position.y < 0.9);
      if (u.carriage) { u.carriage.position.x = run ? Math.sin(t * 1.6 * spd) * 0.95 : u.carriage.position.x * 0.95; }
      if (u.filmTex && run) u.filmTex.offset.y -= dt * 0.35 * spd;
      if (u.roll && run) u.roll.rotation.x += dt * 1.2 * spd;
      if (u.slats) { const N = u.slats.length, L = 4.5; u.beltOff = ((u.beltOff ?? 0) + (run ? dt * 0.12 * spd : 0)) % 1; u.slats.forEach((s: any, i: number) => { s.position.x = ((i / N + u.beltOff) % 1) * L - L / 2; }); }
      if (u.fans) u.fans.forEach((f: any) => { f.rotation.y += dt * (u.rpm ?? 0) / 60 * 2 * Math.PI * 0.06; });
      if (u.smoke) this.animateSmoke(u.smoke, t, run || (u.temp ?? 0) > 100);
      if (u.lamps) u.lamps.forEach((m: any, i: number) => { const on = i === 0 ? (u.status2 === 'ERROR' || u.status2 === 'STOPPED') : i === 1 ? (u.status2 === 'IDLE' || u.status2 === 'MAINTENANCE' || (u.warn && u.status2 === 'RUNNING')) : u.status2 === 'RUNNING';
        m.emissive.setHex(on ? u.lampCol[i] : 0x000000); m.emissiveIntensity = on ? (i === 0 ? 0.6 + 0.4 * Math.sin(t * 8) : 1) : 0; });
      u.status.emissive.setHex(0x000000);
      if (u.alert) { const k = Math.sin(t * 6) * 0.5 + 0.5; u.ring.material.opacity = 0.25 + k * 0.6; u.status.emissive.setRGB(0.5 * k, 0, 0); } else u.ring.material.opacity = 0;
      g.scale.setScalar(u.sel ? 1 + Math.sin(t * 4) * 0.02 : 1);
    });
    const rate = this.flowSpeed; const P = this.path; if (!P || !this.pieces.length) return;
    this.pieces.forEach((m, i) => {
      m.userData.u = (m.userData.u + dt * rate) % 1; const f = m.userData.u * (P.length - 1); const a = Math.floor(f), b = Math.min(a + 1, P.length - 1), k = f - a;
      m.position.lerpVectors(P[a], P[b], k); m.position.y = 0.6 + Math.sin(m.userData.u * 20 + i) * 0.02; m.rotation.y = Math.sin(i) * 0.3; m.visible = rate > 0;
      const tex = (a >= 1 ? this.teeTex.printed : this.teeTex.blank)[m.userData.ci]; if (m.material.map !== tex) { m.material.map = tex; m.material.needsUpdate = true; }
    });
  }

  /** Apply a new /api/twin/state to the scene; the selected machine is highlighted and the camera target moves to it. */
  sync(s: any, selected: string) {
    if (!s) return; this.selected = selected; const used: Record<string, number> = {};
    for (const m of s.machines) {
      let g = this.machines.get(m.id);
      if (!g) { g = this.makeMachine(m); const idx = (used[m.zone] = (used[m.zone] ?? 0)); g.position.set(ZX[m.zone] ?? 0, 0, -1.7 + idx * 2.3); g.userData.sensor.position.set(-1.05 + idx * 2.1, 3.3 + (Object.keys(ZX).indexOf(m.zone) % 2) * 0.55, idx * 0.3); this.scene.add(g); this.machines.set(m.id, g); }
      used[m.zone] = (used[m.zone] ?? 0) + 1;
      const u = g.userData; const x = m.metrics ?? {};
      u.running = m.status === 'RUNNING'; u.status2 = m.status; u.alert = m.status === 'ERROR' || m.status === 'STOPPED'; u.sel = selected === m.id; u.speed = m.speed; u.temp = m.temperature; u.rpm = x.fanRpm ?? 0;
      u.warn = (m.alarms ?? []).some((a: any) => a.level !== 'INFO');
      u.heatLevel = m.temperature == null ? 0 : Math.max(0, Math.min(1, (m.temperature - 60) / Math.max(1, m.nominalTemperature - 60 + 25)));
      u.status.color.setHex(COLOR[m.status] ?? 0x9a9388);
      if (u.tanks) u.tanks.forEach((liq: any, i: number) => { const v = Math.max(0.02, (x[INK_KEY[i]] ?? 100) / 100); liq.scale.y = v; liq.position.y = 1.62 - 0.19 * (1 - v); });
      if (u.roll) { const r = Math.max(0.1, Math.min(1, (x.filmRemainingM ?? 40) / 60)); u.roll.scale.set(1, 0.45 + 0.55 * r, 0.45 + 0.55 * r); }
      this.paintSensor(u.sensor, m); this.paintScreen(g, m); this.paintDial(g, x.pressureBar ?? null);
      if (selected === m.id) this.focus.set(g.position.x, 0.8, g.position.z);
    }
    if (!selected) this.focus.set(0, 0.4, 0);
    const run = s.machines.filter((m: any) => m.status === 'RUNNING').length; this.flowSpeed = run ? 0.04 + 0.03 * run : 0;
  }
}
