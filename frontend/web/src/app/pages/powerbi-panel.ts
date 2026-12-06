import { Component, ElementRef, ViewChild, inject, signal, OnDestroy, AfterViewInit } from '@angular/core';
import { ApiService } from '../api.service';

interface BiReport { key: string; reportId: string; embedUrl: string }
const TITLES: Record<string, string> = { main: 'Analyse', operations: 'Production et commandes', quality: 'Qualité', inventory: 'Stocks', sales: 'Ventes' };

/**
 * Power BI embedded report. Shown only when the gateway reports Power BI as configured (PBI_* env vars);
 * otherwise nothing is rendered and the native dashboard below stays the single source of truth.
 * The embed token is short-lived and renewed before it expires.
 */
@Component({
  selector: 'pf-powerbi', standalone: true,
  template: `
  @if (reports().length) {
    <div class="card rise pbi">
      <div class="pbi-head"><h3>Analyse Power BI</h3>
        @if (reports().length > 1) { <div class="seg">@for (r of reports(); track r.key) { <button type="button" [class.on]="r.key === active()" (click)="show(r.key)">{{ title(r.key) }}</button> }</div> }
      </div>
      @if (error()) { <p class="muted">{{ error() }} Les indicateurs natifs ci-dessous restent disponibles.</p> }
      <div #host class="pbi-host"></div>
    </div>
  }`,
  styles: [`.pbi{padding:16px;margin-bottom:16px}.pbi-head{display:flex;justify-content:space-between;align-items:center;gap:12px;flex-wrap:wrap}.pbi-host{height:620px;margin-top:10px;border-radius:10px;overflow:hidden}
  .seg{display:flex;gap:6px}.seg button{border:1px solid var(--line,#ddd);background:transparent;border-radius:999px;padding:6px 14px;cursor:pointer}.seg .on{background:var(--accent,#e85d0c);color:#fff;border-color:transparent}`],
})
export class PowerBiPanel implements AfterViewInit, OnDestroy {
  private api = inject(ApiService);
  @ViewChild('host') host?: ElementRef<HTMLDivElement>;
  reports = signal<BiReport[]>([]); active = signal(''); error = signal('');
  private pbi: any; private report: any; private timer: any;
  title = (k: string) => TITLES[k] ?? k;

  ngAfterViewInit() {
    this.api.get<any>('/api/bi/embed-config').subscribe({
      next: c => { if (c?.enabled && c.reports?.length) { this.reports.set(c.reports); setTimeout(() => this.show(c.reports[0].key)); } },
      error: () => { /* 403 / gateway without BI: native dashboard only */ },
    });
  }
  ngOnDestroy() { clearTimeout(this.timer); try { this.pbi?.reset(this.host?.nativeElement); } catch { /* already gone */ } }

  async show(key: string) {
    this.active.set(key); this.error.set(''); clearTimeout(this.timer);
    this.api.get<any>('/api/bi/embed-token', { report: key }).subscribe({
      next: async t => {
        try {
          const m: any = await import('powerbi-client');
          this.pbi ??= new m.service.Service(m.factories.hpmFactory, m.factories.wpmpFactory, m.factories.routerFactory);
          const el = this.host!.nativeElement; this.pbi.reset(el);
          this.report = this.pbi.embed(el, { type: 'report', id: t.reportId, embedUrl: t.embedUrl, accessToken: t.token, tokenType: 1,
            settings: { panes: { filters: { visible: false } }, navContentPaneEnabled: true, background: 1 } });
          this.report.on('error', () => this.error.set('Le rapport Power BI n\'a pas pu s\'afficher.'));
          const ms = Math.max(60_000, new Date(t.expiration).getTime() - Date.now() - 120_000);
          this.timer = setTimeout(() => this.refresh(key), ms);
        } catch { this.error.set('Power BI n\'a pas pu être chargé.'); }
      },
      error: () => this.error.set('Power BI est indisponible pour le moment.'),
    });
  }
  private refresh(key: string) {
    this.api.get<any>('/api/bi/embed-token', { report: key }).subscribe({
      next: async t => { try { await this.report?.setAccessToken(t.token); this.timer = setTimeout(() => this.refresh(key), Math.max(60_000, new Date(t.expiration).getTime() - Date.now() - 120_000)); } catch { /* next show() recovers */ } },
    });
  }
}
