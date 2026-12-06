import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DatePipe } from '@angular/common';
import { ApiService, errorText } from '../api.service';
import { AuthService } from '../auth.service';
import { ExportButtons } from './exports';

@Component({
  selector: 'pf-planning', standalone: true, imports: [FormsModule, DatePipe, ExportButtons],
  template: `
    <div class="row" style="justify-content:space-between"><h1>Planning</h1>
      <div class="row">
        <input type="date" [(ngModel)]="from" (change)="load()"> → <input type="date" [(ngModel)]="to" (change)="load()">
        @if (lead()) { <button class="secondary" (click)="sync()">Importer les OF</button> }
        <pf-export [items]="[{ label: 'Planning PDF', url: pdfUrl(), file: 'planning.pdf' }]" />
      </div></div>
    @if (error()) { <div class="error">{{ error() }}</div> } @if (info()) { <div class="info">{{ info() }}</div> }
    <div class="card"><div class="form">
      <div><label>Titre *</label><input [(ngModel)]="n.title"></div>
      <div><label>Type</label><select [(ngModel)]="n.kind"><option>MEETING</option><option>MAINTENANCE</option><option>DELIVERY</option><option>PRODUCTION</option><option>OTHER</option></select></div>
      <div><label>Début *</label><input type="datetime-local" [(ngModel)]="n.start"></div>
      <div><label>Fin *</label><input type="datetime-local" [(ngModel)]="n.end"></div>
      <div><label>Lieu</label><input [(ngModel)]="n.location"></div>
      <div><label>Participants</label><select multiple style="height:70px" [(ngModel)]="n.attendees">@for (u of people(); track u.username) { <option [value]="u.username">{{ u.displayName || u.username }}</option> }</select></div>
      <div><button (click)="add()">+ Planifier</button></div></div></div>
    <table><thead><tr><th>Début</th><th>Fin</th><th>Type</th><th>Titre</th><th>Lieu</th><th>Participants</th><th></th></tr></thead><tbody>
      @for (e of events(); track e.id) {
        <tr><td>{{ e.startAt | date:'dd/MM HH:mm' }}</td><td>{{ e.endAt | date:'dd/MM HH:mm' }}</td><td><span class="badge">{{ e.kind }}</span></td><td>{{ e.title }}</td><td>{{ e.location }}</td><td>{{ e.attendees.join(', ') }}</td>
          <td><button class="secondary" (click)="del(e)">Supprimer</button></td></tr>
      } @empty { <tr><td colspan="7">Aucun événement sur la période.</td></tr> }</tbody></table>`,
})
export class PlanningPage implements OnInit {
  private api = inject(ApiService); auth = inject(AuthService);
  events = signal<any[]>([]); people = signal<any[]>([]); error = signal(''); info = signal('');
  from = new Date().toISOString().slice(0, 10); to = new Date(Date.now() + 14 * 864e5).toISOString().slice(0, 10); n: any = { kind: 'MEETING', attendees: [] };
  lead() { return this.auth.hasAny('ADMIN', 'MANAGER', 'PRODUCTION_MANAGER'); }
  pdfUrl() { return `/api/documents/planning.pdf?from=${this.from}&to=${this.to}`; }
  ngOnInit() { this.api.get('/api/comm/directory').subscribe({ next: (p: any) => this.people.set(p), error: () => {} }); this.load(); }
  load() { const f = new Date(this.from + 'T00:00:00').getTime(), t = new Date(this.to + 'T23:59:59').getTime();
    this.api.get('/api/comm/planning', { from: f, to: t }).subscribe({ next: (e: any) => this.events.set(e), error: e => this.error.set(errorText(e)) }); }
  add() { if (!this.n.title?.trim() || !this.n.start || !this.n.end) { this.error.set('Titre, début et fin sont obligatoires'); return; }
    this.api.post('/api/comm/planning', { title: this.n.title, kind: this.n.kind, location: this.n.location, attendees: this.n.attendees, startAt: new Date(this.n.start).getTime(), endAt: new Date(this.n.end).getTime() })
      .subscribe({ next: () => { this.n = { kind: 'MEETING', attendees: [] }; this.error.set(''); this.load(); }, error: e => this.error.set(errorText(e)) }); }
  del(e: any) { this.api.delete(`/api/comm/planning/${e.id}`).subscribe({ next: () => this.load(), error: x => this.error.set(errorText(x)) }); }
  sync() { this.api.post('/api/comm/planning/sync-production').subscribe({ next: (r: any) => { this.info.set(`OF importés : ${r.created} créés, ${r.updated} mis à jour`); this.load(); }, error: e => this.error.set(errorText(e)) }); }
}
