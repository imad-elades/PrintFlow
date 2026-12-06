import { Component, Input, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { errorText } from '../api.service';

export interface ExportItem { label: string; url: string; file: string }

/** Downloads a file from the document-service through the gateway (the auth interceptor adds the bearer token). */
@Component({
  selector: 'pf-export', standalone: true,
  template: `
    <span class="row" style="display:inline-flex">
      @for (i of items; track i.url) { <button class="secondary" [disabled]="busy()" (click)="get(i)">⬇ {{ i.label }}</button> }
    </span>
    @if (error()) { <span class="error" style="margin-left:8px">{{ error() }}</span> }`,
})
export class ExportButtons {
  @Input() items: ExportItem[] = [];
  private http = inject(HttpClient);
  busy = signal(false); error = signal('');
  get(i: ExportItem) {
    this.busy.set(true); this.error.set('');
    this.http.get(i.url, { responseType: 'blob' }).subscribe({
      next: b => { const a = document.createElement('a'); a.href = URL.createObjectURL(b); a.download = i.file; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 2000); this.busy.set(false); },
      error: e => { this.busy.set(false); this.error.set(e?.status === 403 ? 'Export refusé pour votre rôle.' : errorText({ status: e?.status, message: 'Export impossible' })); },
    });
  }
}
