import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorText } from '../api.service';
import { AuthService } from '../auth.service';

const COLS: [string, string][] = [['TODO', 'À faire'], ['DOING', 'En cours'], ['REVIEW', 'À valider'], ['DONE', 'Terminé']];

@Component({
  selector: 'pf-agile', standalone: true, imports: [FormsModule],
  styles: [`
    .board { display:grid; grid-template-columns:repeat(4,1fr); gap:12px; align-items:start; }
    .col { background:var(--surface2); border:1px solid var(--line); border-radius:var(--radius); padding:8px; min-height:200px; } .col h3 { margin:4px 6px 8px; font-size:13px; }
    .t { background:var(--surface); border:1px solid var(--line); border-radius:var(--radius); padding:8px 10px; margin-bottom:8px; } .t small { opacity:.7; display:block; }
    .P-URGENT { border-left:4px solid #b3261e; } .P-HIGH { border-left:4px solid #d97706; } .P-MEDIUM { border-left:4px solid #2563eb; } .P-LOW { border-left:4px solid #9ca3af; }
  `],
  template: `
    <div class="row" style="justify-content:space-between"><h1>Agile : tableau, sprints, tâches</h1>
      <div class="row">
        <select [(ngModel)]="sprintFilter" (change)="load()"><option value="">Tout le tableau</option>@for (s of sprints(); track s.id) { <option [value]="s.id">{{ s.name }} ({{ s.status }})</option> }</select>
        <label><input type="checkbox" [(ngModel)]="mineOnly" (change)="load()"> Mes tâches</label>
      </div></div>
    @if (error()) { <div class="error">{{ error() }}</div> }
    @if (stats(); as s) { <div class="card row">À faire <b>{{ s.todo }}</b> · En cours <b>{{ s.doing }}</b> · À valider <b>{{ s.review }}</b> · Terminé <b>{{ s.done }}</b> · En retard <b>{{ s.overdue }}</b> · Assignées à moi <b>{{ s.mine }}</b></div> }
    <div class="card"><div class="form">
      <div><label>Titre *</label><input [(ngModel)]="nt.title" placeholder="Ex : Régler la presse M-PRESS-01"></div>
      <div><label>Assigné à</label><select [(ngModel)]="nt.assignee"><option value="">--</option>@for (u of people(); track u.username) { <option [value]="u.username">{{ u.displayName || u.username }}</option> }</select></div>
      <div><label>Priorité</label><select [(ngModel)]="nt.priority"><option>LOW</option><option>MEDIUM</option><option>HIGH</option><option>URGENT</option></select></div>
      <div><label>Points</label><input type="number" [(ngModel)]="nt.points"></div>
      <div><label>Échéance</label><input type="date" [(ngModel)]="nt.dueDate"></div>
      <div><label>Sprint</label><select [(ngModel)]="nt.sprintId"><option value="">--</option>@for (s of sprints(); track s.id) { <option [value]="s.id">{{ s.name }}</option> }</select></div>
      <div><label>Lié à (OF / commande)</label><input [(ngModel)]="nt.refLabel" placeholder="Ex : OF-2026-0007"></div>
      <div><button (click)="add()">+ Ajouter la tâche</button></div></div></div>
    @if (lead()) {
      <div class="card row"><b>Sprint</b><input style="max-width:180px" placeholder="Nom" [(ngModel)]="ns.name"><input type="date" [(ngModel)]="ns.startDate"><input type="date" [(ngModel)]="ns.endDate"><input style="max-width:240px" placeholder="Objectif" [(ngModel)]="ns.goal">
        <button class="secondary" (click)="addSprint()">Créer</button>
        @for (s of sprints(); track s.id) { <span class="badge">{{ s.name }} · {{ s.status }} · {{ s.pointsDone }}/{{ s.pointsTotal }} pts</span>
          @if (s.status === 'PLANNED') { <button class="secondary" (click)="sprintAct(s.id, 'start')">Démarrer</button> }
          @if (s.status === 'ACTIVE') { <button class="secondary" (click)="sprintAct(s.id, 'close')">Clôturer</button> } }</div>
    }
    <div class="board">
      @for (c of cols; track c[0]) {
        <div class="col"><h3>{{ c[1] }} ({{ in(c[0]).length }})</h3>
          @for (t of in(c[0]); track t.id) {
            <div class="t" [class]="'t P-' + t.priority"><b>{{ t.title }}</b>
              <small>{{ t.assignee || 'non assignée' }} · {{ t.points }} pt · {{ t.priority }}@if (t.dueDate) { · {{ t.dueDate }} }</small>
              @if (t.refLabel) { <small>🔗 {{ t.refLabel }}</small> }
              <div class="row" style="margin-top:6px">
                @for (o of cols; track o[0]) { @if (o[0] !== t.status) { <button class="secondary" style="padding:2px 7px;font-size:11px" (click)="move(t, o[0])">→ {{ o[1] }}</button> } }
              </div></div>
          }
        </div>
      }
    </div>`,
})
export class AgilePage implements OnInit {
  private api = inject(ApiService); auth = inject(AuthService);
  cols = COLS; board = ''; tasks = signal<any[]>([]); sprints = signal<any[]>([]); people = signal<any[]>([]); stats = signal<any>(null); error = signal('');
  sprintFilter = ''; mineOnly = false; nt: any = { priority: 'MEDIUM', points: 1 }; ns: any = {};
  lead() { return this.auth.hasAny('ADMIN', 'MANAGER', 'PRODUCTION_MANAGER'); }
  in(s: string) { return this.tasks().filter(t => t.status === s); }
  ngOnInit() {
    this.api.get('/api/comm/directory').subscribe({ next: (p: any) => this.people.set(p), error: () => {} });
    this.api.get('/api/comm/agile/boards').subscribe({ next: (b: any) => { this.board = b[0]?.id; this.load(); }, error: e => this.error.set(errorText(e)) });
  }
  load() {
    if (!this.board) return;
    this.api.get(`/api/comm/agile/boards/${this.board}/tasks`, { sprintId: this.sprintFilter, assignee: this.mineOnly ? 'me' : '' }).subscribe({ next: (t: any) => this.tasks.set(t), error: e => this.error.set(errorText(e)) });
    this.api.get(`/api/comm/agile/boards/${this.board}/sprints`).subscribe({ next: (s: any) => this.sprints.set(s), error: () => {} });
    this.api.get('/api/comm/agile/stats').subscribe({ next: (s: any) => this.stats.set(s), error: () => {} });
  }
  add() { if (!this.nt.title?.trim()) { this.error.set('Le titre est obligatoire'); return; }
    const b = { ...this.nt, sprintId: this.nt.sprintId || null, assignee: this.nt.assignee || null, dueDate: this.nt.dueDate || null };
    this.api.post(`/api/comm/agile/boards/${this.board}/tasks`, b).subscribe({ next: () => { this.nt = { priority: 'MEDIUM', points: 1 }; this.error.set(''); this.load(); }, error: e => this.error.set(errorText(e)) }); }
  move(t: any, s: string) { this.api.post(`/api/comm/agile/tasks/${t.id}/move`, { status: s }).subscribe({ next: () => this.load(), error: e => this.error.set(errorText(e)) }); }
  addSprint() { this.api.post(`/api/comm/agile/boards/${this.board}/sprints`, this.ns).subscribe({ next: () => { this.ns = {}; this.error.set(''); this.load(); }, error: e => this.error.set(errorText(e)) }); }
  sprintAct(id: string, a: string) { this.api.post(`/api/comm/agile/sprints/${id}/${a}`).subscribe({ next: () => this.load(), error: e => this.error.set(errorText(e)) }); }
}
