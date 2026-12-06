import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { HttpClient } from '@angular/common/http';
import { DatePipe, JsonPipe } from '@angular/common';
import { ApiService, errorText } from '../api.service';
import { AuthService } from '../auth.service';
import { ExportButtons, ExportItem } from '../modules/exports';

export interface Column { key: string; label: string; badge?: boolean; date?: boolean; ref?: { endpoint: string; label: string } }
export interface Field { key: string; label: string; type?: 'text' | 'number' | 'select' | 'ref'; options?: string[]; required?: boolean; refEndpoint?: string; refLabel?: string }
export interface Action { label: string; method: 'POST' | 'PUT' | 'DOWNLOAD'; url: string; body?: any; roles: string[]; when?: Record<string, string | string[]>; danger?: boolean }
export interface ListConfig {
  title: string; endpoint: string; columns: Column[]; search?: boolean; fields?: Field[]; canCreate?: string[]; link?: string; newLink?: string;
  statusFilter?: string[]; exports?: ExportItem[]; defaultFilter?: Record<string, string>; actions?: Action[];
}

/** One data-driven page used for every simple list / create / action screen. */
@Component({
  selector: 'pf-list',
  standalone: true,
  imports: [FormsModule, RouterLink, DatePipe, JsonPipe, ExportButtons],
  template: `
    <div class="row" style="justify-content:space-between"><h1>{{ cfg.title }}</h1>
      <div class="row">
        @if (cfg.exports) { <pf-export [items]="cfg.exports" /> }
        @if (newLink && auth.hasAny('ADMIN','SALES','QUALITY')) { <a class="btn" [routerLink]="newLink">+ Nouveau</a> }
        @if (cfg.fields && canCreate()) { <button (click)="creating.set(!creating())">{{ creating() ? 'Fermer' : '+ Créer' }}</button> }
      </div></div>
    @if (error()) { <div class="error">{{ error() }}</div> }
    @if (info()) { <div class="info">{{ info() }}</div> }
    @if (creating() && cfg.fields) {
      <div class="card"><div class="form">
        @for (f of cfg.fields; track f.key) {
          <div><label>{{ f.label }}{{ f.required ? ' *' : '' }}</label>
            @if (f.type === 'select') { <select [(ngModel)]="form[f.key]"><option value="">--</option>@for (o of f.options!; track o) { <option [value]="o">{{ o }}</option> }</select> }
            @else if (f.type === 'ref') { <select [(ngModel)]="form[f.key]"><option value="">--</option>@for (o of refs[f.key] ?? []; track o.id) { <option [value]="o.id">{{ o[f.refLabel!] }}</option> }</select> }
            @else { <input [type]="f.type === 'number' ? 'number' : 'text'" [(ngModel)]="form[f.key]"> }
          </div>
        }
        <div><button (click)="create()">Enregistrer</button></div>
      </div></div>
    }
    <div class="row" style="margin-bottom:10px">
      @if (cfg.search) { <input style="max-width:260px" placeholder="Rechercher…" [(ngModel)]="q" (keyup.enter)="load()"> <button class="secondary" (click)="load()">Rechercher</button> }
      @if (cfg.statusFilter) { <select style="max-width:200px" [(ngModel)]="statusSel" (change)="load()"><option value="">Tous les statuts</option>@for (s of cfg.statusFilter; track s) { <option [value]="s">{{ s }}</option> }</select> }
      <span class="muted">{{ total() }} résultat(s)</span>
    </div>
    <table>
      <thead><tr>@for (c of cfg.columns; track c.key) { <th>{{ c.label }}</th> } @if (cfg.link || cfg.actions) { <th></th> }</tr></thead>
      <tbody>
        @for (r of rows(); track $index) {
          <tr>
            @for (c of cfg.columns; track c.key) {
              <td>
                @if (c.badge) { <span class="badge" [class.ok]="good(r[c.key]) || (c.key === 'low' && r[c.key] === false)" [class.bad]="bad(r[c.key])" [class.warn]="warn(r[c.key])">{{ label(c.key, r[c.key]) }}</span> }
                @else if (c.date) { {{ r[c.key] | date:'dd/MM/yyyy HH:mm' }} }
                @else if (c.ref) { {{ names[c.key]?.[r[c.key]] ?? short(r[c.key]) }} }
                @else { {{ r[c.key] }} }
              </td>
            }
            @if (cfg.link || cfg.actions) {
              <td><div class="row">
                @if (cfg.link) { <a [routerLink]="[cfg.link, r.id]">Ouvrir</a> }
                @for (a of cfg.actions ?? []; track a.label) {
                  @if (allowed(a) && matches(a, r)) { <button [class.danger]="a.danger" (click)="run(a, r)">{{ a.label }}</button> }
                }
              </div></td>
            }
          </tr>
        } @empty { <tr><td [attr.colspan]="cfg.columns.length + 1" class="empty"><svg viewBox="0 0 64 64" aria-hidden="true"><rect x="12" y="10" width="40" height="44" rx="4"/><path d="M22 24h20M22 32h20M22 40h12"/></svg><div>Aucune donnée pour le moment.</div></td></tr> }
      </tbody>
    </table>
  `,
})
export class ListPage implements OnInit {
  private api = inject(ApiService);
  private http = inject(HttpClient);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  auth = inject(AuthService);
  cfg!: ListConfig;
  newLink?: string;
  rows = signal<any[]>([]); total = signal(0); error = signal(''); info = signal(''); creating = signal(false);
  q = ''; statusSel = ''; form: Record<string, any> = {}; refs: Record<string, any[]> = {}; names: Record<string, Record<string, string>> = {};
  short(v: any) { const t = String(v ?? ''); return t.length > 12 ? t.slice(0, 8) + '…' : t; }

  ngOnInit() {
    this.cfg = this.route.snapshot.data['config'];
    this.newLink = this.route.snapshot.data['newLink'] ?? this.cfg.newLink;
    this.load();
    this.cfg.columns.filter(c => c.ref).forEach(c => this.api.get(c.ref!.endpoint, { size: 200 }).subscribe({
      next: p => { const m: Record<string, string> = {}; for (const x of (p.content ?? p)) m[x.id] = x[c.ref!.label] ?? x.name ?? x.id; this.names[c.key] = m; }, error: () => {} }));
    (this.cfg.fields ?? []).filter(f => f.type === 'ref').forEach(f =>
      this.api.get(f.refEndpoint!, { size: 200 }).subscribe({ next: p => this.refs[f.key] = p.content ?? p, error: () => {} }));
  }
  allowed(a: Action) { return this.auth.hasAny(...a.roles); }
  canCreate() { return (this.cfg.canCreate ?? []).length > 0 && this.auth.hasAny(...this.cfg.canCreate!); }
  load() {
    const params: Record<string, any> = { size: 50, ...(this.cfg.defaultFilter ?? {}) };
    if (this.q) params['search'] = this.q;
    if (this.statusSel) params['status'] = this.statusSel;
    this.api.get(this.cfg.endpoint, params).subscribe({
      next: p => { const list = Array.isArray(p) ? p : p.content; this.rows.set(list); this.total.set(Array.isArray(p) ? list.length : (p.page?.totalElements ?? list.length)); this.error.set(''); },
      error: e => this.error.set(errorText(e)),
    });
  }
  create() {
    const body: Record<string, any> = {};
    for (const f of this.cfg.fields!) {
      const v = this.form[f.key];
      if (v === undefined || v === '' || v === null) { if (f.required) { this.error.set(`Champ obligatoire : ${f.label}`); return; } continue; }
      body[f.key] = f.type === 'number' ? Number(v) : v;
    }
    this.api.post(this.cfg.endpoint, body).subscribe({
      next: () => { this.form = {}; this.creating.set(false); this.info.set('Enregistré.'); this.load(); },
      error: e => this.error.set(errorText(e)),
    });
  }
  matches(a: Action, r: any) {
    return !a.when || Object.entries(a.when).every(([k, v]) => Array.isArray(v) ? v.includes(r[k]) : r[k] === v);
  }
  run(a: Action, r: any) {
    if (a.method === 'DOWNLOAD') { this.http.get(a.url.replace('{id}', r.id), { responseType: 'blob' }).subscribe({ next: b => { const x = document.createElement('a'); x.href = URL.createObjectURL(b); x.download = (a.body?.file ?? 'document').replace('{id}', String(r.id).slice(0, 8)); x.click(); }, error: e => this.error.set(errorText(e)) }); return; }
    const url = a.url.replace('{id}', r.id);
    this.api.post(url, a.body ?? null).subscribe({
      next: res => { this.info.set(a.label + ' : OK'); this.error.set(''); if (res?.order?.id) this.router.navigate(['/orders', res.order.id]); else this.load(); },
      error: e => this.error.set(errorText(e)),
    });
  }
  label(k: string, v: any) { if (typeof v === 'boolean') return k === 'low' ? (v ? 'Bas' : 'OK') : (v ? 'Oui' : 'Non'); return v; }
  good(v: any) { return ['PASSED', 'DONE', 'COMPLETED', 'DELIVERED', 'READY', 'APPROVED', 'ACCEPTED', 'RUNNING', 'INFO'].includes(String(v)); }
  bad(v: any) { return ['FAILED', 'ERROR', 'CANCELLED', 'REJECTED', 'CRITICAL', 'HIGH', 'true'].includes(String(v)); }
  warn(v: any) { return ['REWORK_REQUIRED', 'PAUSED', 'STOPPED', 'MAINTENANCE', 'WARNING', 'MEDIUM', 'PENDING', 'SENT', 'DRAFT'].includes(String(v)); }
}
