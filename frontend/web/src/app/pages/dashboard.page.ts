import { Component, inject, OnInit, signal, computed } from '@angular/core';
import { RouterLink } from '@angular/router';
import { forkJoin, of, catchError } from 'rxjs';
import { ApiService } from '../api.service';
import { AuthService } from '../auth.service';
import { PowerBiPanel } from './powerbi-panel';

const ORDER_FLOW = ['DRAFT', 'CONFIRMED', 'IN_PRODUCTION', 'QUALITY_CHECK', 'READY', 'SHIPPED', 'DELIVERED', 'CANCELLED'];
const LABEL: Record<string, string> = { DRAFT: 'Brouillon', CONFIRMED: 'Confirmée', IN_PRODUCTION: 'En production', QUALITY_CHECK: 'Contrôle qualité', READY: 'Prête', SHIPPED: 'Expédiée', DELIVERED: 'Livrée', CANCELLED: 'Annulée',
  PLANNED: 'Planifiée', RELEASED: 'Lancée', IN_PROGRESS: 'En cours', PAUSED: 'En pause', COMPLETED: 'Terminée', late: 'En retard' };
const TONE: Record<string, string> = { DRAFT: '#9aa4b2', CONFIRMED: '#2457c5', IN_PRODUCTION: '#b7791f', QUALITY_CHECK: '#7c5cc4', READY: '#1d7a4a', SHIPPED: '#3b8f8f', DELIVERED: '#5b6675', CANCELLED: '#b4232c' };

interface TodoDef { label: string; roles: string[]; url: string; pred: (r: any) => boolean; link: string }
const TODOS: TodoDef[] = [
  { label: 'devis brouillons à envoyer', roles: ['SALES'], url: '/api/quotes', pred: r => r.status === 'DRAFT', link: '/quotes' },
  { label: 'devis envoyés en attente de réponse', roles: ['SALES'], url: '/api/quotes', pred: r => r.status === 'SENT', link: '/quotes' },
  { label: 'visuels à valider', roles: ['SALES'], url: '/api/artwork-versions?status=PENDING', pred: r => r.status === 'PENDING', link: '/artworks' },
  { label: 'commandes brouillon à confirmer', roles: ['SALES'], url: '/api/orders', pred: r => r.status === 'DRAFT', link: '/orders' },
  { label: 'paiements à encaisser (livraison / virement)', roles: ['SALES', 'MANAGER'], url: '/api/payments', pred: r => r.status === 'REQUIRES_PAYMENT' && (r.method === 'COD' || r.method === 'BANK_TRANSFER'), link: '/payments' },
  { label: 'ordres de fabrication à lancer', roles: ['PRODUCTION_MANAGER'], url: '/api/production-orders', pred: r => r.status === 'PLANNED', link: '/production' },
  { label: 'ordres de fabrication en cours', roles: ['PRODUCTION_MANAGER', 'OPERATOR'], url: '/api/production-orders', pred: r => r.status === 'IN_PROGRESS' || r.status === 'RELEASED', link: '/production' },
  { label: 'ordres de fabrication en pause', roles: ['PRODUCTION_MANAGER'], url: '/api/production-orders', pred: r => r.status === 'PAUSED', link: '/production' },
  { label: 'mes tâches à réaliser', roles: ['OPERATOR'], url: '/api/production-operations/mine', pred: r => r.status !== 'DONE' && r.status !== 'COMPLETED', link: '/my-tasks' },
  { label: 'incidents de production déclarés', roles: ['OPERATOR', 'MANAGER'], url: '/api/incidents', pred: () => true, link: '/incidents' },
  { label: 'articles sous le seuil de stock', roles: ['WAREHOUSE', 'PRODUCTION_MANAGER'], url: '/api/stocks', pred: r => r.low === true, link: '/stocks' },
  { label: 'inspections qualité enregistrées', roles: ['QUALITY'], url: '/api/quality-inspections', pred: () => true, link: '/inspections' },
  { label: 'inspections non conformes', roles: ['QUALITY'], url: '/api/quality-inspections', pred: r => String(r.result).toUpperCase().startsWith('FAIL') || String(r.result).toUpperCase().includes('NON'), link: '/inspections' },
  { label: 'commandes en contrôle qualité', roles: ['QUALITY'], url: '/api/orders', pred: r => r.status === 'QUALITY_CHECK', link: '/orders' },
  { label: 'demandes de maintenance ouvertes', roles: ['MAINTENANCE'], url: '/api/maintenance-orders', pred: r => r.status === 'OPEN', link: '/maintenance' },
  { label: 'maintenances en cours', roles: ['MAINTENANCE'], url: '/api/maintenance-orders', pred: r => r.status === 'IN_PROGRESS', link: '/maintenance' },
  { label: 'machines en erreur ou arrêtées', roles: ['MAINTENANCE', 'MANAGER'], url: '/api/machines', pred: r => r.status === 'ERROR' || r.status === 'STOPPED', link: '/machines' },
];
const GREET: Record<string, string> = { SALES: 'Votre journée commerciale', OPERATOR: 'Votre poste de travail', WAREHOUSE: 'Votre magasin', QUALITY: 'Contrôle qualité', MAINTENANCE: 'Maintenance des machines', PRODUCTION_MANAGER: "Pilotage de l'atelier", MANAGER: 'Vue de direction' };

/** Dashboard: each block degrades on its own (403 / service down) so a role only sees what it may read. */
@Component({
  selector: 'pf-dashboard', standalone: true, imports: [RouterLink, PowerBiPanel],
  template: `
  <h1>Tableau de bord</h1>
  <p class="muted">Atelier en direct · {{ auth.username }} · {{ now }}</p>

  <pf-powerbi />
  @if (todos().length) {
    <div class="card rise todo"><h3>{{ greeting() }}</h3>
      @for (t of todos(); track t.label) { <a class="t" [routerLink]="t.link" [class.zero]="t.n === 0"><b>{{ t.n }}</b><span>{{ t.label }}</span><em>Ouvrir →</em></a> }
    </div>
  }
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
    .todo .t { display:flex; align-items:center; gap:14px; padding:10px 0; border-top:1px solid var(--line); text-decoration:none; color:inherit; transition:background .15s; } .todo .t:first-of-type { border-top:0; }
    .todo .t b { font-size:26px; min-width:44px; font-variant-numeric:tabular-nums; } .todo .t span { flex:1; } .todo .t em { font-style:normal; color:var(--accent); font-size:13px; } .todo .t.zero { opacity:.55; } .todo .t.zero b { color:var(--text2); }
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
  todos = signal<{ label: string; n: number; link: string }[]>([]);
  greeting = () => { const r = Object.keys(GREET).find(k => this.auth.hasAny(k) && !this.auth.hasAny('ADMIN')); return r ? GREET[r] : 'À faire maintenant'; };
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

  private loadTodos() {
    const mine = TODOS.filter(t => !this.auth.hasAny('ADMIN') && this.auth.hasAny(...t.roles));
    if (!mine.length) return;
    const urls = [...new Set(mine.map(t => t.url))];
    forkJoin(Object.fromEntries(urls.map(u => [u, this.api.get(u, u.includes('?') ? {} : { size: 200 }).pipe(catchError(() => of(null)))]))).subscribe((res: any) => {
      this.todos.set(mine.filter(t => res[t.url] !== null).map(t => { const d = res[t.url]; const rows = Array.isArray(d) ? d : d?.content ?? []; return { label: t.label, n: rows.filter(t.pred).length, link: t.link }; }));
    });
  }

  ngOnInit() {
    this.loadTodos();
    let failed = 0;
    const safe = (u: string) => this.api.get(u).pipe(catchError(() => { failed++; return of(null); }));
    forkJoin({ o: safe('/api/orders/stats'), p: safe('/api/production-orders/stats'), q: safe('/api/quality/kpis'), l: safe('/api/production-orders/late'), a: safe('/api/stock-alerts'), pa: safe('/api/quality/pareto') })
      .subscribe(r => {
        const prod = r.p ? { ...r.p, ...(r.p['byStatus'] ?? {}) } : null;
        this.orders.set(r.o); this.prodStats.set(prod); this.qk.set(r.q);
        this.late.set(Array.isArray(r.l) ? r.l : r.l?.content ?? []);
        this.alerts.set(Array.isArray(r.a) ? r.a : r.a?.content ?? []);
        this.pareto.set(Array.isArray(r.pa) ? r.pa : []);
        this.denied.set(failed > 0); this.loading.set(false);
      });
  }
}
