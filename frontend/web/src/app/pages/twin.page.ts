import { Component, ElementRef, inject, OnDestroy, OnInit, signal, ViewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorText } from '../api.service';
import { AuthService } from '../auth.service';
import { MachinePanelComponent } from './twin/machine-panel.component';
import { NestingComponent } from './twin/nesting.component';
import { TwinScene } from './twin/scene';

const RISK_FR: Record<string, string> = { FAIBLE: 'Faible', MOYEN: 'Moyen', ELEVE: 'Élevé' };

/** Digital twin: detailed 3D model of the shop floor (three.js, loaded on demand), live IoT gauges and counters per machine, nesting and what-if simulation. Data: /api/twin/*. */
@Component({
  selector: 'pf-twin', standalone: true, imports: [FormsModule, MachinePanelComponent, NestingComponent],
  styles: [`.top { display:grid; grid-template-columns: 1fr; gap:16px; }
    .view { position:relative; background:linear-gradient(#efe9df,#e4ddd0); border:1px solid var(--line); border-radius:14px; height:560px; overflow:hidden; }
    .view canvas { width:100%; height:100%; display:block; } .hint { position:absolute; left:12px; bottom:8px; font-size:12px; color:var(--text2); right:12px; }
    .view .hint { background:rgba(239,233,223,.85); border-radius:6px; padding:2px 6px; pointer-events:none; }
    @media (max-width: 700px) { .view { height:max(480px, 72vh); } .hint { font-size:11px; } }
    .kpis { display:grid; grid-template-columns: repeat(auto-fit, minmax(110px, 1fr)); gap:10px; margin-bottom:14px; } .k { background:var(--surface); border:1px solid var(--line); border-radius:12px; padding:10px 12px; }
    .k b { display:block; font-size:21px; font-variant-numeric:tabular-nums; } .k span { color:var(--text2); font-size:11px; } .k.al b { color:var(--bad); }
    .tabs { display:flex; gap:6px; flex-wrap:wrap; margin-bottom:10px; } .tabs button { padding:6px 12px; border-radius:20px; background:var(--surface2); color:var(--text); border:1px solid var(--line); font-size:13px; cursor:pointer; } .tabs button.on { background:var(--accent); color:#fff; border-color:var(--accent); }
    .dot { display:inline-block; width:8px; height:8px; border-radius:50%; margin-right:6px; }
    .sub { color:var(--text2); font-size:12px; } .sim { margin-top:18px; } .ctl { display:flex; gap:14px; flex-wrap:wrap; align-items:flex-end; margin:10px 0; }
    .ctl label { display:flex; flex-direction:column; gap:4px; font-size:12px; color:var(--text2); } .panel { background:var(--surface); border:1px solid var(--line); border-radius:14px; padding:14px 16px; }`],
  template: `<h1>Jumeau numérique et IoT</h1>
  <p class="sub">Modèle 3D de l'atelier alimenté en direct par les capteurs des machines (température, pression, encres, compteurs, énergie) et la production · rafraîchi toutes les 5 s · cliquez une machine pour la détailler</p>
  @if (error()) { <div class="error" role="alert">{{ error() }}</div> }
  @if (state(); as s) {
    <div class="kpis">
      <div class="k"><b>{{ s.kpi.running }} / {{ s.kpi.machines }}</b><span>machines en marche</span></div>
      <div class="k"><b>{{ s.kpi.unitsPerHour }}</b><span>pièces / heure</span></div>
      <div class="k"><b>{{ s.kpi.avgOee ?? '–' }}{{ s.kpi.avgOee != null ? ' %' : '' }}</b><span>TRS moyen (OEE)</span></div>
      <div class="k"><b>{{ s.kpi.powerKw ?? 0 }} kW</b><span>puissance instantanée</span></div>
      <div class="k"><b>{{ s.kpi.avgHealth ?? '–' }}%</b><span>santé moyenne</span></div>
      <div class="k" [class.al]="s.kpi.alarms > 0"><b>{{ s.kpi.alarms }}</b><span>alarmes actives</span></div>
      <div class="k"><b>{{ s.kpi.backlogUnits ?? '–' }}</b><span>pièces restantes{{ s.kpi.backlogUnits ? ' · ' + s.kpi.hoursToClearBacklog + ' h' : '' }}</span></div>
    </div>
  }
  <div class="top">
    <div class="view" #host aria-label="Vue 3D de l'atelier">@if (!gl()) { <div class="sub" style="padding:16px">Vue 3D indisponible sur ce navigateur : utilisez le détail des machines.</div> }
      <span class="hint">Glisser pour tourner · molette pour zoomer · clic sur une machine pour la détailler · chariots d'impression, plateaux de presse, tapis, ventilateurs et niveaux d'encre suivent les mesures</span></div>
    <div class="panel">
      @if (state(); as s) {
        <div class="tabs" role="tablist">@for (m of s.machines; track m.id) { <button role="tab" [class.on]="current()?.id === m.id" (click)="select(m.id)"><i class="dot" [style.background]="dot(m.status)"></i>{{ m.code }}</button> }</div>
        <pf-machine-panel [m]="current()" />
      } @else { <div class="skeleton"></div> }
    </div>
  </div>
  <div style="margin-top:18px"><pf-nesting /></div>
  @if (canSim) {
    <div class="card sim"><h2 style="margin:0">Simulation « et si ? »</h2>
      <div class="sub">Changez la vitesse d'une machine (ou de toutes) et voyez l'effet estimé sur le débit, la température et le retard.</div>
      <div class="ctl">
        <label>Machine<select [(ngModel)]="simMachine"><option value="">Toutes</option>@for (m of state()?.machines ?? []; track m.id) { <option [value]="m.id">{{ m.code }}</option> }</select></label>
        <label>Vitesse : {{ factor }}×<input type="range" min="0.5" max="1.5" step="0.05" [(ngModel)]="factor" /></label>
        <label>Durée (heures)<input type="number" min="1" max="168" [(ngModel)]="hours" style="width:90px" /></label>
        <button (click)="simulate()">Lancer la simulation</button>
      </div>
      @if (sim(); as r) {
        <div class="kpis" style="grid-template-columns:repeat(4,1fr)">
          <div class="k"><b>{{ r.currentUnitsPerHour }} → {{ r.projectedUnitsPerHour }}</b><span>pièces / h</span></div>
          <div class="k"><b>{{ r.projectedUnits }}</b><span>pièces sur {{ r.hours }} h</span></div>
          <div class="k"><b>{{ r.backlogUnits ?? '–' }}</b><span>pièces restantes</span></div>
          <div class="k"><b>{{ r.backlogUnits ? r.hoursToClearBacklog + ' h' : '–' }}</b><span>pour tout terminer</span></div>
        </div>
        <table style="margin-top:12px"><thead><tr><th>Machine</th><th>Pièces/h</th><th>Pièces projetées</th><th>Température stable</th><th>Risque de surchauffe</th></tr></thead><tbody>
          @for (m of r.machines; track m.id) { <tr><td><b>{{ m.code }}</b>{{ m.applied ? '' : ' (inchangée)' }}</td><td>{{ m.currentUnitsPerHour }} → {{ m.unitsPerHour }}</td><td>{{ m.projectedUnits }}</td><td>{{ m.projectedTemperature }} °C</td>
            <td><span class="badge" [class.ok]="m.overheatRisk==='FAIBLE'" [class.warn]="m.overheatRisk==='MOYEN'" [class.bad]="m.overheatRisk==='ELEVE'">{{ risk(m.overheatRisk) }}</span></td></tr> }
        </tbody></table>
        <p class="sub">{{ r.model }}</p>
      }
    </div>
  }`,
})
export class TwinPage implements OnInit, OnDestroy {
  private api = inject(ApiService); private auth = inject(AuthService);
  @ViewChild('host', { static: true }) host!: ElementRef<HTMLElement>;
  state = signal<any>(null); sim = signal<any>(null); error = signal(''); sel = signal(''); gl = signal(true);
  simMachine = ''; factor = 1.2; hours = 8; canSim = this.auth.hasAny('ADMIN', 'MANAGER', 'PRODUCTION_MANAGER');
  risk = (s: string) => RISK_FR[s] ?? s;
  private timer: any; private scene?: TwinScene;
  ngOnInit() { this.load(); this.timer = setInterval(() => { if (!document.hidden) this.load(); }, 5000); this.initThree(); }
  ngOnDestroy() { clearInterval(this.timer); this.scene?.dispose(); }
  current() { const s = this.state(); if (!s || !s.machines.length) return null; return s.machines.find((m: any) => m.id === this.sel()) ?? s.machines[0]; }
  dot(st: string) { return '#' + ({ RUNNING: 0x2f9e6b, IDLE: 0x9a9388, STOPPED: 0xd9a21b, ERROR: 0xc23a3a, MAINTENANCE: 0x3a7bc2 } as Record<string, number>)[st]?.toString(16).padStart(6, '0'); }
  load() { this.api.get('/api/twin/state').subscribe({ next: (s: any) => { this.state.set(s); this.error.set(''); this.scene?.sync(s, this.sel()); }, error: e => this.error.set(errorText(e)) }); }
  select(id: string) { this.sel.set(id); this.scene?.sync(this.state(), id); }
  simulate() { this.api.post('/api/twin/simulate', { speedFactor: Number(this.factor), hours: Number(this.hours), machineId: this.simMachine || null }).subscribe({ next: (r: any) => { this.sim.set(r); this.error.set(''); }, error: e => this.error.set(errorText(e)) }); }
  private async initThree() {
    try {
      const T = await import('three'); const { OrbitControls } = await import('three/examples/jsm/controls/OrbitControls.js');
      this.scene = new TwinScene(T, OrbitControls, this.host.nativeElement); this.scene.onSelect = id => this.select(id);
      if (this.state()) this.scene.sync(this.state(), this.sel());
    } catch (e) { console.error(e); this.gl.set(false); }
  }
}
