import { Component, inject, OnInit, signal, computed } from '@angular/core';
import { RouterLink } from '@angular/router';
import { forkJoin, of, catchError } from 'rxjs';
import { ApiService } from '../api.service';
import { AuthService } from '../auth.service';

const ORDER_FLOW = ['DRAFT', 'CONFIRMED', 'IN_PRODUCTION', 'QUALITY_CHECK', 'READY', 'SHIPPED', 'DELIVERED', 'CANCELLED'];
const LABEL: Record<string, string> = { DRAFT: 'Brouillon', CONFIRMED: 'Confirmée', IN_PRODUCTION: 'En production', QUALITY_CHECK: 'Contrôle qualité', READY: 'Prête', SHIPPED: 'Expédiée', DELIVERED: 'Livrée', CANCELLED: 'Annulée',
  PLANNED: 'Planifiée', RELEASED: 'Lancée', IN_PROGRESS: 'En cours', PAUSED: 'En pause', COMPLETED: 'Terminée', late: 'En retard' };
const TONE: Record<string, string> = { DRAFT: '#9aa4b2', CONFIRMED: '#2457c5', IN_PRODUCTION: '#b7791f', QUALITY_CHECK: '#7c5cc4', READY: '#1d7a4a', SHIPPED: '#3b8f8f', DELIVERED: '#5b6675', CANCELLED: '#b4232c' };

/** Dashboard: each block degrades on its own (403 / service down) so a role only sees what it may read. */
@Component({
  selector: 'pf-dashboard', standalone: true, imports: [RouterLink],
  template: `
  <h1>Tableau de bord</h1>
  <p class="muted">Atelier en direct · {{ auth.username }} · {{ now }}</p>

  @if (loading()) { <div class="grid"><div class="card"><div class="skeleton"></div><div class="skeleton"></div></div><div class="card"><div class="skeleton"></div><div class="skeleton"></div></div></div> }
  @else {
    <div class="hero rise">
      @for (k of hero(); track k.label) {
        <div class="card"><h3>{{ k.label }}</h3><div class="big" [style.color]="k.bad ? 'var(--bad)' : 'inherit'">{{ k.value }}</div><div class="muted">{{ k.sub }}</div></div>
      }
    </div>

    @if (pipeline().length) {
      <div class="card rise"><h3>Pipeline des commandes</h3>
        <div class="pipe" role="img" aria-label="Répartition des commandes par statut">
          @for (s of pipeline(); track s.key) { @if (s.n > 0) { <div [style.flex]="s.n" [style.background]="s.color" [title]="s.label + ' : ' + s.n"><span>{{ s.n }}</span></div> } }
        </div>
        <div class="legend">@for (s of pipeline(); track s.key) { <span><i [style.background]="s.color"></i>{{ s.label }} <b>{{ s.n }}</b></span> }</div>
      </div>
    }

    <div class="grid">
      @if (prod()) { <div class="card rise"><h3>Atelier</h3>
        @for (s of prod(); track s.key) { <div class="kpi"><span>{{ s.label }}</span><b [style.color]="s.key === 'late' && s.n > 0 ? 'var(--bad)' : 'inherit'">{{ s.n }}</b></div> } </div> }
      @if (quality().length) { <div class="card rise"><h3>Qualité</h3>
        @for (s of quality(); track s.label) { <div class="kpi"><span>{{ s.label }}</span><b>{{ s.value }}</b></div> } </div> }
    </div>

    @if (pareto().length) { <div class="card rise"><h3>Pareto des défauts</h3>
      @for (p of pareto(); track p.type) {
        <div class="par"><span class="pl">{{ p.type }}</span>
          <div class="pb"><i [style.width.%]="p.quantity / paretoMax() * 100"></i><u [style.left.%]="p.cumulativePercent" [title]="'cumul ' + p.cumulativePercent + ' %'"></u></div>
          <b>{{ p.quantity }}</b><em>{{ p.cumulativePercent }} %</em></div>
      }
      <p class="muted" style="margin:8px 0 0">Barre : quantité · repère noir : % cumulé (règle des 80/20).</p></div> }

    @if (late().length) { <div class="card rise"><h3>Production en retard</h3>
      @for (l of late(); track l.id) { <div class="kpi"><a [routerLink]="['/production', l.id]">{{ l.reference }}</a><span>échéance {{ l.dueDate }}</span></div> } </div> }

    @if (alerts().length) { <div class="card rise"><h3>Stock sous le seuil</h3>
      @for (a of alerts(); track $index) {
        <div class="gauge"><div class="row" style="justify-content:space-between"><span>{{ a.sku ?? a.materialId }} · {{ a.name }}</span><b>{{ a.available ?? a.onHand }} / {{ a.minThreshold }}</b></div>
        <div class="bar"><i [style.width.%]="pct(a)" style="background:var(--bad)"></i></div></div> } </div> }

    @if (denied()) { <p class="muted">Certains blocs ne sont pas affichés : ils ne sont pas accessibles avec votre rôle ou le service est momentanément indisponible.</p> }
  }
  `,
  styles: [`
    .hero { display:grid; grid-template-columns:repeat(auto-fit,minmax(200px,1fr)); gap:22px; }
    .big { font:600 56px/1 'IBM Plex Sans',sans-serif; ; font-variant-numeric:tabular-nums; }
    .pipe { display:flex; height:38px; border:1px solid var(--line2); } .pipe > div { display:flex; align-items:center; justify-content:center; color:#fff; font:600 12px 'IBM Plex Sans',sans-serif; border-right:2px solid var(--ink); min-width:26px; mix-blend-mode:normal; }
    .pipe > div:last-child { border-right:0; } .pipe span { text-shadow:0 0 3px #0008; }
    .legend { display:flex; flex-wrap:wrap; gap:6px 18px; margin-top:12px; font-size:13px; } .legend i { display:inline-block; width:11px; height:11px; border:1.5px solid var(--ink); margin-right:6px; }
    .gauge { margin-bottom:10px; }
    .par { display:grid; grid-template-columns:170px 1fr 46px 56px; gap:10px; align-items:center; margin:7px 0; font-size:13px; }
    .pb { position:relative; height:16px; border:1px solid var(--line2); background:var(--surface); } .pb i { display:block; height:100%; background:var(--accent); }
    .pb u { position:absolute; top:-5px; width:4px; height:22px; background:var(--ink); margin-left:-2px; }
    .par em { font:12px 'IBM Plex Sans',sans-serif; font-style:normal; color:var(--text2); } .par b { text-align:right; }
  `],
})
export class DashboardPage implements OnInit {
  private api = inject(ApiService); auth = inject(AuthService);
  now = new Date().toLocaleDateString('fr-FR', { weekday: 'long', day: 'numeric', month: 'long' });
  loading = signal(true); denied = signal(false);
  orders = signal<Record<string, number> | null>(null); prodStats = signal<Record<string, number> | null>(null); qk = signal<Record<string, any> | null>(null);
  late = signal<any[]>([]); pareto = signal<any[]>([]);
  paretoMax = computed(() => Math.max(1, ...this.pareto().map(p => Number(p.quantity)))); alerts = signal<any[]>([]);

  pipeline = computed(() => { const o = this.orders(); return o ? ORDER_FLOW.map(k => ({ key: k, label: LABEL[k], n: Number(o[k] ?? 0), color: TONE[k] })) : []; });
  prod = computed(() => { const p = this.prodStats(); return p ? ['PLANNED', 'RELEASED', 'IN_PROGRESS', 'PAUSED', 'COMPLETED', 'late'].map(k => ({ key: k, label: LABEL[k], n: Number(p[k] ?? 0) })) : null; });
  quality = computed(() => { const q = this.qk(); if (!q) return [];
    const pc = (v: any) => (Number(v) * 100).toFixed(1).replace('.', ',') + ' %';
    return [
      { label: 'Pièces inspectées', value: q['inspectedTotal'] }, { label: 'Pièces défectueuses', value: q['defectTotal'] },
      { label: 'Taux de conformité', value: pc(q['conformityRate']) }, { label: 'Taux de rebut', value: pc(q['rejectRate']) },
      { label: 'Maintenances ouvertes', value: q['openMaintenance'] }]; });
  hero = computed(() => {
    const o = this.orders(), p = this.prodStats(), h: { label: string; value: any; sub: string; bad?: boolean }[] = [];
    if (o) { const total = Object.values(o).reduce((a, b) => a + Number(b), 0); h.push({ label: 'Commandes', value: total, sub: `${o['DELIVERED'] ?? 0} livrées` }); }
    if (p) { h.push({ label: 'En cours', value: Number(p['IN_PROGRESS'] ?? 0) + Number(p['RELEASED'] ?? 0), sub: `${p['PLANNED'] ?? 0} planifiées` }); h.push({ label: 'En retard', value: p['late'] ?? 0, sub: 'ordres de production', bad: Number(p['late'] ?? 0) > 0 }); }
    h.push({ label: 'Alertes stock', value: this.alerts().length, sub: 'matières sous le seuil', bad: this.alerts().length > 0 });
    return h;
  });
  humanize(k: string) { return k.replace(/([A-Z])/g, ' $1').toLowerCase().replace(/^./, c => c.toUpperCase()); }
  pct(a: any) { const t = Number(a.minThreshold) || 1; return Math.max(4, Math.min(100, (Number(a.available ?? a.onHand) / t) * 100)); }

  ngOnInit() {
    let failed = 0;
    const safe = (u: string) => this.api.get(u).pipe(catchError(() => { failed++; return of(null); }));
    forkJoin({ o: safe('/api/orders/stats'), p: safe('/api/production-orders/stats'), q: safe('/api/quality/kpis'), l: safe('/api/production-orders/late'), a: safe('/api/stock-alerts'), pa: safe('/api/quality/pareto') })
      .subscribe(r => {
        this.orders.set(r.o); this.prodStats.set(r.p); this.qk.set(r.q);
        this.late.set(Array.isArray(r.l) ? r.l : r.l?.content ?? []);
        this.alerts.set(Array.isArray(r.a) ? r.a : r.a?.content ?? []);
        this.pareto.set(Array.isArray(r.pa) ? r.pa : []);
        this.denied.set(failed > 0); this.loading.set(false);
      });
  }
}
