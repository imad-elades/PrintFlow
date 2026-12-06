import { DecimalPipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { DatePipe } from '@angular/common';
import { ApiService, errorText } from '../api.service';
import { AuthService } from '../auth.service';
import { ExportButtons } from '../modules/exports';

const NEXT: Record<string, string[]> = {
  CONFIRMED: ['CANCELLED'], IN_PRODUCTION: ['CANCELLED'], QUALITY_CHECK: ['READY'], READY: ['SHIPPED'], SHIPPED: ['DELIVERED'], DRAFT: ['CANCELLED'],
};

@Component({
  selector: 'pf-order-detail', standalone: true, imports: [DecimalPipe, FormsModule, DatePipe, ExportButtons],
  template: `
  @if (error()) { <div class="error">{{ error() }}</div> }
  @if (d(); as d) {
    <h1>Commande {{ d.order.orderNumber }} <span class="badge">{{ d.order.status }}</span></h1>
    <div class="card">Total : <b>{{ d.order.totalAmount }}</b> MAD · Livraison souhaitée : {{ d.order.requiredDate || 'non précisée' }} · Production liée : {{ d.productionLinked ? 'oui' : 'non' }}</div>
    @if (auth.hasAny('ADMIN','MANAGER','SALES')) { <pf-export [items]="[{ label: 'Bon de commande', url: '/api/documents/orders/' + d.order.id + '/order-slip.pdf', file: 'bon-commande-' + d.order.orderNumber + '.pdf' }, { label: 'Bon de livraison', url: '/api/documents/orders/' + d.order.id + '/delivery-note.pdf', file: 'bon-livraison-' + d.order.orderNumber + '.pdf' }]" /> }
    <div class="row">
      @if (d.order.status === 'DRAFT' && auth.hasAny('ADMIN','SALES')) { <button (click)="act('confirm')">Confirmer (RG01/RG02)</button> }
      @if (d.order.status === 'CONFIRMED' && !d.productionLinked && auth.hasAny('ADMIN','SALES')) { <button (click)="act('retry-production')">Relancer la création de l'OF</button> }
      @for (t of next(d.order.status); track t) { <button class="secondary" (click)="go(t)">→ {{ t }}</button> }
      <input style="max-width:240px" placeholder="Commentaire (optionnel)" [(ngModel)]="comment">
    </div>
    <h3>Articles</h3>
    <table><thead><tr><th>Variante</th><th>Qté</th><th>PU</th><th>Total ligne</th><th>Notes</th></tr></thead><tbody>
      @for (i of d.items; track i.id) { <tr><td>{{ i.description || i.productVariantId }}</td><td>{{ i.quantity }}</td><td>{{ i.unitPrice }}</td><td>{{ (i.quantity * i.unitPrice) | number:'1.2-2' }}</td><td>{{ i.customizationNotes }}</td></tr> }</tbody></table>
    <h3>Historique</h3>
    <table><thead><tr><th>Date</th><th>De</th><th>Vers</th><th>Par</th><th>Commentaire</th></tr></thead><tbody>
      @for (h of d.history; track h.id) { <tr><td>{{ h.createdAt | date:'dd/MM/yyyy HH:mm' }}</td><td>{{ h.fromStatus }}</td><td>{{ h.toStatus }}</td><td>{{ h.changedBy }}</td><td>{{ h.comment }}</td></tr> }</tbody></table>
  }`,
})
export class OrderDetailPage implements OnInit {
  private api = inject(ApiService); private route = inject(ActivatedRoute); auth = inject(AuthService);
  d = signal<any>(null); error = signal(''); comment = '';
  next(s: string) { return NEXT[s] ?? []; }
  ngOnInit() { this.load(); }
  load() { this.api.get(`/api/orders/${this.route.snapshot.paramMap.get('id')}`).subscribe({ next: d => this.d.set(d), error: e => this.error.set(errorText(e)) }); }
  act(a: string) { this.api.post(`/api/orders/${this.d().order.id}/${a}`).subscribe({ next: d => { this.d.set(d); this.error.set(''); }, error: e => this.error.set(errorText(e)) }); }
  go(to: string) { this.api.post(`/api/orders/${this.d().order.id}/transition`, { toStatus: to, comment: this.comment || null }).subscribe({ next: d => { this.d.set(d); this.error.set(''); }, error: e => this.error.set(errorText(e)) }); }
}
