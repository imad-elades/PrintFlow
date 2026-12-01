import { Component, Input } from '@angular/core';
import { GaugeComponent } from './gauge.component';

export const STATUS_FR: Record<string, string> = { RUNNING: 'En marche', IDLE: 'Au repos', STOPPED: 'Arrêtée', ERROR: 'Erreur', MAINTENANCE: 'Maintenance' };
const INKS = [{ k: 'inkC', n: 'Cyan', c: '#00a6d6' }, { k: 'inkM', n: 'Magenta', c: '#d6247f' }, { k: 'inkY', n: 'Jaune', c: '#f2c500' }, { k: 'inkK', n: 'Noir', c: '#26221d' }, { k: 'inkW', n: 'Blanc', c: '#e9e6df' }];

/** Detail of one machine: gauges, counters, ink tanks, trend and OEE. All values come from the machine's telemetry (/api/twin/state). */
@Component({
  selector: 'pf-machine-panel', standalone: true, imports: [GaugeComponent],
  styles: [`:host { display:block; } .wrap { columns: 3 340px; column-gap:28px; } section { break-inside:avoid; margin-bottom:8px; } .head { display:flex; justify-content:space-between; align-items:center; gap:10px; flex-wrap:wrap; } .sub { color:var(--text2); font-size:12px; }
    .gauges { display:grid; grid-template-columns: repeat(auto-fit, minmax(118px, 1fr)); gap:6px; margin:10px 0; }
    .tiles { display:grid; grid-template-columns: repeat(auto-fill, minmax(118px, 1fr)); gap:8px; } .t { background:var(--surface2); border-radius:10px; padding:9px 11px; } .t b { display:block; font-size:19px; font-variant-numeric:tabular-nums; } .t span { font-size:11px; color:var(--text2); }
    h3 { margin:14px 0 6px; font-size:13px; color:var(--text2); text-transform:uppercase; letter-spacing:.04em; }
    .tanks { display:flex; gap:14px; align-items:flex-end; flex-wrap:wrap; } .tank { text-align:center; font-size:11px; color:var(--text2); } .tank .cyl { width:30px; height:76px; border:2px solid var(--line2); border-radius:7px 7px 9px 9px; position:relative; overflow:hidden; background:var(--surface2); margin:0 auto 3px; }
    .tank .cyl i { position:absolute; left:0; right:0; bottom:0; transition:height .8s; } .tank .cyl.low { border-color:var(--bad); animation: blink 1.2s infinite; } @keyframes blink { 50% { opacity:.55 } }
    .tank b { display:block; color:var(--text); font-size:12px; } .lin { margin:7px 0; font-size:12px; } .lin .bar { height:9px; margin:3px 0 0; } .lin .bar i { transition:width .8s; }
    .oee { display:grid; grid-template-columns: 90px 1fr 46px; gap:6px 8px; align-items:center; font-size:12px; } .oee .bar { height:8px; margin:0; }
    .al { list-style:none; padding:0; margin:6px 0 0; display:grid; gap:5px; } .al li { padding:6px 10px; border-radius:8px; font-size:13px; } .al .CRITIQUE { background:var(--bad-bg); color:var(--bad); } .al .ALERTE { background:var(--warn-bg); color:var(--warn); } .al .INFO { background:var(--accent-weak); color:var(--accent); }
    svg.spark { width:100%; height:70px; } .fan { display:inline-block; } .fan.on { animation: spin .5s linear infinite; } @keyframes spin { to { transform: rotate(360deg) } }`],
  template: `@if (m) {
    <div class="head"><div><b style="font-size:17px">{{ m.code }}</b> <span class="sub">· {{ m.name }}</span></div>
      <span class="badge" [class.ok]="m.status==='RUNNING'" [class.bad]="m.status==='ERROR'" [class.warn]="m.status==='STOPPED'||m.status==='MAINTENANCE'">{{ st(m.status) }}</span></div>
    <div class="sub">{{ m.stale ? 'Signal ancien : ' : 'Dernier signal : ' }}{{ m.lastSignalAt ? (m.lastSignalAt.slice(11, 19) + ' UTC') : 'aucun' }}</div>

    <div class="wrap"><section>
    <div class="gauges">
      <pf-gauge [value]="m.temperature" [min]="0" [max]="m.maxTemperature * 1.15" [warn]="warnT" [crit]="m.maxTemperature" unit="°C" [label]="m.type==='PRESS' ? 'Plateau' : m.type==='DRYER' ? 'Tunnel' : 'Tête / film'" [decimals]="1" />
      @if (m.type === 'PRESS') { <pf-gauge [value]="x('pressureBar')" [min]="0" [max]="8" [warn]="6" [crit]="7" unit="bar" label="Pression d'air" [decimals]="2" /> }
      @if (m.type === 'DRYER') { <pf-gauge [value]="x('beltSpeedMpm')" [min]="0" [max]="2" unit="m/min" label="Vitesse tapis" [decimals]="2" /><pf-gauge [value]="x('fanRpm')" [min]="0" [max]="2000" [warn]="1700" [crit]="1900" unit="tr/min" label="Ventilateurs" /> }
      @if (m.type === 'DTF') { <pf-gauge [value]="m.speed" [min]="0" [max]="1.5" [warn]="1.3" [crit]="1.45" unit="×" label="Vitesse d'impression" [decimals]="2" /><pf-gauge [value]="x('humidityPct')" [min]="0" [max]="100" [warn]="65" [crit]="80" unit="% HR" label="Humidité" [decimals]="0" /> }
      <pf-gauge [value]="x('powerKw')" [min]="0" [max]="pMax" [warn]="pMax * .8" [crit]="pMax * .95" unit="kW" label="Puissance" [decimals]="2" />
      <pf-gauge [value]="x('vibrationMms')" [min]="0" [max]="10" [warn]="5" [crit]="7" unit="mm/s" label="Vibrations" [decimals]="1" />
    </div>

    <h3>Compteurs</h3>
    <div class="tiles">
      <div class="t"><b>{{ f(m.counter) }}</b><span>cycles (compteur machine)</span></div>
      <div class="t"><b>{{ f(x('goodCount')) }}</b><span>pièces bonnes (depuis démarrage)</span></div>
      <div class="t"><b>{{ f(x('rejectCount')) }}</b><span>rebuts{{ rejectRate }}</span></div>
      <div class="t"><b>{{ m.unitsPerHour }}</b><span>pièces / heure</span></div>
      <div class="t"><b>{{ m.cycleTimeSeconds ? m.cycleTimeSeconds + ' s' : '–' }}</b><span>temps de cycle</span></div>
      <div class="t"><b>{{ f(x('runtimeH'), 1) }} h</b><span>heures de marche</span></div>
      <div class="t"><b>{{ f(x('energyKwh'), 1) }} kWh</b><span>énergie cumulée</span></div>
      @if (m.type === 'PRESS') { <div class="t"><b>{{ x('dwellTimeS') != null ? x('dwellTimeS') + ' s' : '–' }}</b><span>temps de pose</span></div> }
      @if (m.type === 'DRYER') { <div class="t"><b>{{ f(x('exhaustTempC'), 1) }} °C</b><span>température d'extraction</span> </div> }
    </div>

    </section><section>
    @if (m.type === 'DTF' && x('inkC') != null) {
      <h3>Encres, film et récupération</h3>
      <div class="tanks">
        @for (i of inks; track i.k) { <div class="tank"><div class="cyl" [class.low]="(x(i.k) ?? 100) < 15"><i [style.height.%]="x(i.k) ?? 0" [style.background]="i.c"></i></div><b>{{ f(x(i.k)) }} %</b>{{ i.n }}</div> }
        <div style="flex:1; min-width:170px">
          <div class="lin">Film restant : <b>{{ f(x('filmRemainingM'), 1) }} m</b><div class="bar"><i [style.width.%]="min100((x('filmRemainingM') ?? 0) / 60 * 100)" [style.background]="(x('filmRemainingM') ?? 99) < 10 ? 'var(--bad)' : 'var(--accent)'"></i></div></div>
          <div class="lin">Bac de récupération : <b>{{ f(x('wasteTankPct'), 0) }} %</b><div class="bar"><i [style.width.%]="x('wasteTankPct') ?? 0" [style.background]="(x('wasteTankPct') ?? 0) > 85 ? 'var(--bad)' : '#d9a21b'"></i></div></div>
        </div>
      </div>
    }

    @if (m.history?.length > 1) {
      <h3>Température sur les derniers relevés</h3>
      <svg class="spark" viewBox="0 0 300 70" preserveAspectRatio="none" role="img" aria-label="Courbe de température">
        <line x1="0" [attr.y1]="yOf(m.nominalTemperature)" x2="300" [attr.y2]="yOf(m.nominalTemperature)" stroke="var(--ok)" stroke-dasharray="4 3" stroke-width="1"/>
        <polyline [attr.points]="line" fill="none" stroke="var(--accent)" stroke-width="2" vector-effect="non-scaling-stroke"/>
      </svg>
      <div class="sub">Ligne verte : température nominale ({{ m.nominalTemperature }} °C) · {{ m.history.length }} relevés</div>
    }

    </section><section>
    @if (m.oee) {
      <h3>Performance globale (TRS / OEE)</h3>
      <div class="oee">
        <span>Disponibilité</span><div class="bar"><i [style.width.%]="m.oee.availability"></i></div><b>{{ m.oee.availability }}%</b>
        <span>Performance</span><div class="bar"><i [style.width.%]="m.oee.performance"></i></div><b>{{ m.oee.performance }}%</b>
        <span>Qualité</span><div class="bar"><i [style.width.%]="m.oee.quality"></i></div><b>{{ m.oee.quality }}%</b>
        <span><b>TRS</b></span><div class="bar"><i [style.width.%]="m.oee.oee" style="background:var(--ok)"></i></div><b>{{ m.oee.oee }}%</b>
      </div>
    }
    <h3>Alarmes</h3>
    @if (m.alarms?.length) { <ul class="al">@for (a of m.alarms; track $index) { <li [class]="a.level"><b>{{ a.level }}</b> · {{ a.text }}</li> }</ul> } @else { <div class="sub">Aucune alarme active.</div> }
    </section></div>
  }`,
})
export class MachinePanelComponent {
  @Input() m: any;
  inks = INKS;
  st = (s: string) => STATUS_FR[s] ?? s;
  x(k: string): number | null { const v = this.m?.metrics?.[k]; return v == null ? null : v; }
  f(v: number | null | undefined, d = 0) { return v == null ? '–' : v.toLocaleString('fr-FR', { minimumFractionDigits: d, maximumFractionDigits: d }); }
  min100 = (v: number) => Math.max(0, Math.min(100, v));
  get warnT() { return this.m.nominalTemperature + 0.6 * (this.m.maxTemperature - this.m.nominalTemperature); }
  get pMax() { return this.m.type === 'DRYER' ? 15 : this.m.type === 'PRESS' ? 4 : 2; }
  get rejectRate() { const g = this.x('goodCount'), r = this.x('rejectCount'); return g != null && r != null && g + r > 0 ? ' (' + (100 * r / (g + r)).toFixed(1) + ' %)' : ''; }
  private get range() { const t = this.m.history.map((p: any) => p.temperature).filter((v: any) => v != null); const lo = Math.min(...t, this.m.nominalTemperature) - 3, hi = Math.max(...t, this.m.nominalTemperature) + 3; return [lo, hi]; }
  yOf(v: number) { const [lo, hi] = this.range; return 66 - 62 * (v - lo) / (hi - lo); }
  get line() { const h = this.m.history.filter((p: any) => p.temperature != null); return h.map((p: any, i: number) => `${(i / Math.max(1, h.length - 1) * 300).toFixed(1)},${this.yOf(p.temperature).toFixed(1)}`).join(' '); }
}
