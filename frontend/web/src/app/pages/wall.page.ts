import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { forkJoin, of, catchError, switchMap } from 'rxjs';
import { ApiService } from '../api.service';

interface Tile { id: string; code: string; name: string; type: string; status: string; seenAgo: string; offline: boolean; temp: number | null; counter: number | null; speed: number | null; path: string; last: number | null; max: number; }
const STATUS_FR: Record<string, string> = { RUNNING: 'En marche', IDLE: 'Au repos', STOPPED: 'Arrêtée', ERROR: 'Erreur', MAINTENANCE: 'Maintenance' };

/** Live machine wall: status, last readings and a temperature sparkline per machine, refreshed every 5 s. */
@Component({
  selector: 'pf-wall', standalone: true,
  template: `
  <h1>Atelier en direct</h1>
  <p class="muted">Rafraîchi toutes les 5 s · une machine sans signal depuis plus de 2 minutes est marquée « hors ligne »</p>
  @if (error()) { <div class="error">{{ error() }}</div> }
  @if (tiles().length === 0 && !error()) { <div class="grid"><div class="card"><div class="skeleton"></div><div class="skeleton"></div></div></div> }
  <div class="wall">
    @for (t of tiles(); track t.id) {
      <article class="card tile rise" [class.off]="t.offline" [attr.data-status]="t.status">
        <header><b>{{ t.code }}</b><span class="badge" [class.ok]="t.status==='RUNNING' && !t.offline" [class.bad]="t.status==='ERROR'" [class.warn]="t.status==='STOPPED'||t.status==='MAINTENANCE'||t.offline">{{ t.offline ? 'Hors ligne' : fr(t.status) }}</span></header>
        <div class="muted">{{ t.name }} · {{ t.type }}</div>
        <svg viewBox="0 0 200 48" preserveAspectRatio="none" role="img" [attr.aria-label]="'Température de ' + t.code">
          <polyline [attr.points]="t.path" fill="none" stroke="var(--m)" stroke-width="2" vector-effect="non-scaling-stroke"/>
        </svg>
        <dl>
          <div><dt>Temp.</dt><dd>{{ t.temp ?? '–' }}<small>{{ t.temp !== null ? ' °C' : '' }}</small></dd></div>
          <div><dt>Compteur</dt><dd>{{ t.counter ?? '–' }}</dd></div>
          <div><dt>Vue</dt><dd>{{ t.seenAgo }}</dd></div>
        </dl>
      </article>
    }
  </div>
  `,
  styles: [`
    .wall { display:grid; grid-template-columns:repeat(auto-fill,minmax(270px,1fr)); gap:22px; }
    .tile header { display:flex; justify-content:space-between; align-items:center; margin-bottom:2px; } .tile header b { font:600 22px 'IBM Plex Sans',sans-serif; }
    .tile.off { opacity:.62; } .tile[data-status=ERROR] { border-color:var(--bad); }
    svg { width:100%; height:56px; margin:10px 0 6px; background:repeating-linear-gradient(0deg,transparent 0 11px,var(--line) 11px 12px); border-bottom:2px solid var(--ink); }
    dl { display:grid; grid-template-columns:repeat(3,1fr); gap:8px; margin:0; } dt { font:600 10px 'IBM Plex Sans',sans-serif; text-transform:uppercase; letter-spacing:.1em; color:var(--ink2); }
    dd { margin:0; font:600 20px 'IBM Plex Sans',sans-serif; font-variant-numeric:tabular-nums; } small { font:500 12px 'IBM Plex Sans',sans-serif; }
  `],
})
export class WallPage implements OnInit, OnDestroy {
  private api = inject(ApiService);
  tiles = signal<Tile[]>([]); error = signal('');
  private timer: any;
  fr(s: string) { return STATUS_FR[s] ?? s; }
  ngOnInit() { this.load(); this.timer = setInterval(() => { if (!document.hidden) this.load(); }, 5000); }
  ngOnDestroy() { clearInterval(this.timer); }
  load() {
    this.api.get('/api/machines', { size: 100 }).pipe(
      switchMap((p: any) => {
        const ms: any[] = Array.isArray(p) ? p : p.content ?? [];
        if (!ms.length) return of([] as Tile[]);
        return forkJoin(ms.map(m => this.api.get('/api/telemetry', { machineId: m.id, size: 30, sort: 'recordedAt,desc' }).pipe(
          catchError(() => of({ content: [] })), switchMap((t: any) => of(this.tile(m, (t.content ?? []).slice().reverse()))))));
      })).subscribe({ next: t => { this.tiles.set(t); this.error.set(''); }, error: () => this.error.set('Machines indisponibles pour le moment (service en reprise ?).') });
  }
  tile(m: any, pts: any[]): Tile {
    const temps = pts.map(p => Number(p.temperature)).filter(v => !isNaN(v));
    const lo = Math.min(...temps, 0), hi = Math.max(...temps, 1), span = hi - lo || 1;
    const path = temps.map((v, i) => `${temps.length > 1 ? (i / (temps.length - 1)) * 200 : 100},${46 - ((v - lo) / span) * 42}`).join(' ');
    const last = pts[pts.length - 1];
    const seen = m.lastSeenAt ? Date.parse(m.lastSeenAt) : NaN, age = isNaN(seen) ? Infinity : (Date.now() - seen) / 1000;
    const ago = age === Infinity ? 'jamais' : age < 90 ? `${Math.round(age)} s` : age < 5400 ? `${Math.round(age / 60)} min` : `${Math.round(age / 3600)} h`;
    return { id: m.id, code: m.code, name: m.name, type: m.type, status: m.status, seenAgo: ago, offline: age > 120, temp: last?.temperature ?? null, counter: last?.counter ?? null, speed: last?.speed ?? null, path, last: temps.at(-1) ?? null, max: hi };
  }
}
