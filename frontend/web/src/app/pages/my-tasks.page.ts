import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorText } from '../api.service';

@Component({
  selector: 'pf-my-tasks', standalone: true, imports: [FormsModule],
  template: `
  <h1>Mes tâches</h1>
  @if (error()) { <div class="error">{{ error() }}</div> }
  @for (t of tasks(); track t.id) {
    <div class="card"><b>{{ t.sequence }}. {{ t.name }}</b> <span class="badge">{{ t.status }}</span>
      <div class="muted">OF {{ t.productionOrderId }} · {{ t.completedQuantity }}/{{ t.plannedQuantity }}</div>
      <div class="row"><button (click)="start(t)">Démarrer</button><button (click)="complete(t)">Terminer</button>
        <input style="max-width:260px" placeholder="Décrire un incident" [(ngModel)]="desc[t.id]"><button class="danger" (click)="incident(t)">Signaler</button></div></div>
  } @empty { <p class="muted">Aucune tâche affectée.</p> }`,
})
export class MyTasksPage implements OnInit {
  private api = inject(ApiService);
  tasks = signal<any[]>([]); error = signal(''); desc: Record<string, string> = {};
  ngOnInit() { this.load(); }
  load() { this.api.get('/api/production-operations/mine').subscribe({ next: t => this.tasks.set(t), error: e => this.error.set(errorText(e)) }); }
  private done = { next: () => { this.error.set(''); this.load(); }, error: (e: any) => this.error.set(errorText(e)) };
  start(t: any) { this.api.post(`/api/production-operations/${t.id}/start`).subscribe(this.done); }
  complete(t: any) {
    const n = Number(prompt('Quantité terminée ?', String(t.plannedQuantity))); if (!n) return;
    const rej = Number(prompt('Dont rebuts ?', '0') ?? 0);
    this.api.post(`/api/production-operations/${t.id}/complete`, { completedQuantity: n, goodQuantity: n - rej, rejectedQuantity: rej }).subscribe(this.done);
  }
  incident(t: any) {
    if (!this.desc[t.id]) { this.error.set('Décrivez l\'incident.'); return; }
    this.api.post('/api/incidents', { operationId: t.id, productionOrderId: t.productionOrderId, severity: 'MEDIUM', description: this.desc[t.id] }).subscribe(this.done);
  }
}
