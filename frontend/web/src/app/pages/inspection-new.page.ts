import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { ApiService, errorText } from '../api.service';

@Component({
  selector: 'pf-inspection-new', standalone: true, imports: [FormsModule],
  template: `
  <h1>Nouvelle inspection qualité</h1>
  @if (error()) { <div class="error">{{ error() }}</div> }
  <div class="card form">
    <div><label>Ordre de fabrication *</label><select [(ngModel)]="f.productionOrderId"><option value="">--</option>@for (p of pos(); track p.id) { <option [value]="p.id">{{ p.reference }} ({{ p.status }})</option> }</select></div>
    <div><label>Quantité inspectée *</label><input type="number" [(ngModel)]="f.inspectedQuantity"></div>
    <div><label>Quantité défectueuse *</label><input type="number" [(ngModel)]="f.defectQuantity"></div>
    <div><label>Résultat *</label><select [(ngModel)]="f.result"><option>PASSED</option><option>FAILED</option><option>REWORK_REQUIRED</option></select></div>
    <div><label>Commentaires</label><input [(ngModel)]="f.comments"></div>
    <div><button (click)="save()">Enregistrer</button></div>
    <p class="muted">Un résultat PASSED fait passer la commande en READY (RG08).</p>
  </div>`,
})
export class InspectionNewPage implements OnInit {
  private api = inject(ApiService); private router = inject(Router);
  pos = signal<any[]>([]); error = signal('');
  f: any = { productionOrderId: '', inspectedQuantity: 1, defectQuantity: 0, result: 'PASSED', comments: '' };
  ngOnInit() { this.api.get('/api/production-orders', { size: 100 }).subscribe(p => this.pos.set(p.content ?? p)); }
  save() {
    const po = this.pos().find(p => p.id === this.f.productionOrderId);
    if (!po) { this.error.set('Choisissez un OF.'); return; }
    this.api.post('/api/quality-inspections', { ...this.f, orderId: po.orderId, inspectedQuantity: Number(this.f.inspectedQuantity), defectQuantity: Number(this.f.defectQuantity) })
      .subscribe({ next: () => this.router.navigate(['/inspections']), error: e => this.error.set(errorText(e)) });
  }
}
