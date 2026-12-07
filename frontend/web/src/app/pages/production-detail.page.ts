import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { ApiService, errorText } from '../api.service';
import { AuthService } from '../auth.service';
import { ExportButtons } from '../modules/exports';

@Component({
  selector: 'pf-production-detail', standalone: true, imports: [FormsModule, ExportButtons],
  template: `
  @if (error()) { <div class="error">{{ error() }}</div> }
  @if (d(); as d) {
    <h1>OF {{ d.order.reference }} <span class="badge">{{ d.order.status }}</span></h1>
    <div class="card">Commande {{ d.order.orderNumber }} · prévu {{ d.order.plannedQuantity }} · conformes {{ d.order.goodQuantity }} · rebuts {{ d.order.rejectedQuantity }}</div>
    <pf-export [items]="[{ label: 'Ordre de fabrication PDF', url: '/api/documents/production-orders/' + d.order.id + '.pdf', file: 'OF-' + d.order.reference + '.pdf' }]" />
    @if (auth.hasAny('ADMIN','PRODUCTION_MANAGER')) {
      @if (finished()) { <p class="muted">Cet ordre est {{ d.order.status === 'COMPLETED' ? 'terminé' : 'annulé' }} : aucune action possible.</p> }
      @else {
        <div class="row">
          @if (st() === 'PLANNED') { <button (click)="act('release')">Lancer (réserve le stock, RG04)</button> }
          @if (st() === 'RELEASED') { <button (click)="act('start')">Démarrer</button> }
          @if (st() === 'IN_PROGRESS') { <button class="secondary" (click)="act('pause')">Pause</button> }
          @if (st() === 'PAUSED') { <button (click)="act('resume')">Reprendre</button> }
          @if (st() !== 'IN_PROGRESS') { <button class="danger" (click)="act('cancel')">Annuler</button> }
        </div>
      }
    }
    <h3>Opérations</h3>
    <table><thead><tr><th>#</th><th>Nom</th><th>Statut</th><th>Affecté à</th><th>Fait</th><th></th></tr></thead><tbody>
      @for (o of d.operations; track o.id) { <tr><td>{{ o.sequence }}</td><td>{{ o.name }}</td><td><span class="badge">{{ o.status }}</span></td><td>{{ o.assignedTo }}</td><td>{{ o.completedQuantity }}/{{ o.plannedQuantity }}</td>
        <td><div class="row">
          @if (auth.hasAny('ADMIN','PRODUCTION_MANAGER') && o.status !== 'COMPLETED' && !finished()) { <input style="max-width:140px" placeholder="login opérateur" [(ngModel)]="assignee[o.id]"><button class="secondary" (click)="assign(o)">Affecter</button> }
          @if (auth.hasAny('ADMIN','PRODUCTION_MANAGER','OPERATOR') && st() === 'IN_PROGRESS') {
            @if (o.status === 'READY') { <button (click)="op(o,'start')">Démarrer</button> }
            @if (o.status === 'RUNNING') { <button (click)="complete(o)">Terminer</button> }
          }
        </div></td></tr> }</tbody></table>
    <h3>Besoins matières</h3>
    <table><thead><tr><th>Matière</th><th>Quantité</th><th>Stock</th></tr></thead><tbody>
      @for (r of d.requirements; track r.id) { <tr><td>{{ mat(r.materialId) }}</td><td>{{ r.quantity }}</td><td>{{ r.reservationId ? 'Réservé' : 'Pas encore réservé' }}</td></tr> }</tbody></table>
  }`,
})
export class ProductionDetailPage implements OnInit {
  private api = inject(ApiService); private route = inject(ActivatedRoute); auth = inject(AuthService);
  d = signal<any>(null); error = signal(''); assignee: Record<string, string> = {};
  names: Record<string, string> = {};
  st() { return this.d()?.order?.status; }
  finished() { return this.st() === 'COMPLETED' || this.st() === 'CANCELLED'; }
  mat(id: string) { return this.names[id] ?? ('article ' + String(id).slice(0, 8)); }
  ngOnInit() {
    this.load();
    this.api.get('/api/materials', { size: 500 }).subscribe({ next: (r: any) => { for (const m of (r?.content ?? r ?? [])) this.names[m.id] = m.name; this.d.set(this.d()); }, error: () => {} });
  }
  private id() { return this.route.snapshot.paramMap.get('id'); }
  load() { this.api.get(`/api/production-orders/${this.id()}`).subscribe({ next: d => this.d.set(d), error: e => this.error.set(errorText(e)) }); }
  private done = { next: () => { this.error.set(''); this.load(); }, error: (e: any) => this.error.set(errorText(e)) };
  act(a: string) { this.api.post(`/api/production-orders/${this.id()}/${a}`).subscribe(this.done); }
  op(o: any, a: string) { this.api.post(`/api/production-operations/${o.id}/${a}`).subscribe(this.done); }
  assign(o: any) { this.api.put(`/api/production-operations/${o.id}/assignment`, { assignedTo: this.assignee[o.id] || null }).subscribe(this.done); }
  avail(o: any): number {
    if (o?.availableQuantity != null) return Number(o.availableQuantity);
    const ops = [...(this.d()?.operations ?? [])].sort((a: any, b: any) => a.sequence - b.sequence);
    const prev = ops.filter((x: any) => x.sequence < o.sequence).pop();
    return Number(prev?.goodQuantity ?? o.plannedQuantity);
  }
  complete(o: any) {
    const a = this.avail(o);
    const raw = prompt(`Quantité terminée (max disponible : ${a}) ?`, String(a));
    if (raw === null) return;
    const n = Number(raw);
    if (!Number.isFinite(n) || n <= 0) { this.error.set('Quantité terminée invalide (> 0).'); return; }
    const rawRej = prompt('Dont rebuts ?', '0');
    if (rawRej === null) return;
    const rej = Number(rawRej);
    if (!Number.isFinite(rej) || rej < 0 || rej > n) { this.error.set('Rebuts invalides (entre 0 et la quantité terminée).'); return; }
    this.api.post(`/api/production-operations/${o.id}/complete`, { completedQuantity: n, goodQuantity: n - rej, rejectedQuantity: rej }).subscribe(this.done);
  }
}
