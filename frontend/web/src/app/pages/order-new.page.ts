import { Component, inject, OnInit, signal, computed } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { ApiService, errorText } from '../api.service';

/** 3-step order wizard: client -> lines -> review. Validation per step, nothing is sent before the last step. */
@Component({
  selector: 'pf-order-new', standalone: true, imports: [FormsModule],
  template: `
  <h1>Nouvelle commande</h1>
  <ol class="steps" aria-label="Étapes">
    @for (s of labels; track s; let i = $index) { <li [class.on]="step() === i" [class.done]="step() > i"><b>{{ i + 1 }}</b>{{ s }}</li> }
  </ol>
  @if (error()) { <div class="error" role="alert">{{ error() }}</div> }

  <div class="card form wz">
  @switch (step()) {
    @case (0) {
      <div><label>Client *</label>
        <input placeholder="Filtrer les clients…" [(ngModel)]="filter" style="margin-bottom:8px">
        <select size="6" [(ngModel)]="customerId">@for (c of shown(); track c.id) { <option [value]="c.id">{{ c.customerCode }} · {{ c.displayName }}</option> }</select></div>
      <div><label>Date de livraison souhaitée</label><input type="date" [(ngModel)]="requiredDate"></div>
      <div><label>Notes</label><input [(ngModel)]="notes" maxlength="500"></div>
    }
    @case (1) {
      @for (l of lines; track $index) {
        <div class="row">
          <select [(ngModel)]="l.productVariantId"><option value="">Variante…</option>@for (v of variants(); track v.id) { <option [value]="v.id">{{ v.sku }} ({{ v.size }}/{{ v.color }})</option> }</select>
          <input type="number" min="1" style="max-width:100px" [(ngModel)]="l.quantity" aria-label="Quantité">
          <input placeholder="Personnalisation (texte, logo…)" [(ngModel)]="l.customizationNotes">
          <button class="secondary" (click)="lines.splice($index,1)" aria-label="Retirer la ligne">✕</button>
        </div>
      }
      <button class="secondary" (click)="lines.push({productVariantId:'',quantity:1,customizationNotes:''})">+ Ligne</button>
    }
    @default {
      <h3>Récapitulatif</h3>
      <div class="kpi"><span>Client</span><b>{{ customerName() }}</b></div>
      <div class="kpi"><span>Livraison</span><b>{{ requiredDate || 'non précisée' }}</b></div>
      @for (l of valid(); track $index) { <div class="kpi"><span>{{ skuOf(l.productVariantId) }} {{ l.customizationNotes ? '· ' + l.customizationNotes : '' }}</span><b>× {{ l.quantity }}</b></div> }
      <div class="kpi"><span>Total pièces</span><b>{{ totalQty() }}</b></div>
    }
  }
  <div class="row" style="margin-top:14px">
    @if (step() > 0) { <button class="secondary" (click)="back()">Retour</button> }
    @if (step() < 2) { <button (click)="next()">Continuer</button> }
    @else { <button [disabled]="busy()" (click)="save('order')">Créer la commande</button><button class="secondary" [disabled]="busy()" (click)="save('quote')">Créer un devis</button> }
  </div>
  </div>`,
  styles: [`
    .wz { display:flex; flex-direction:column; align-items:stretch; gap:14px; } .wz select[size] { width:100%; } .wz .row { display:flex; gap:10px; align-items:center; }
    .steps { list-style:none; display:flex; gap:10px; padding:0; margin:0 0 18px; }
    .steps li { flex:1; padding:10px 12px; border:1px solid var(--line2); background:var(--surface); font-weight:600; opacity:.55; }
    .steps li b { display:inline-block; width:24px; height:24px; line-height:24px; text-align:center; background:var(--ink); color:var(--surface); margin-right:8px; font:600 12px 'IBM Plex Sans',sans-serif; }
    .steps li.on { opacity:1; box-shadow:none; } .steps li.done { opacity:1; background:var(--ok-bg); }
  `],
})
export class OrderNewPage implements OnInit {
  private api = inject(ApiService); private router = inject(Router);
  labels = ['Client', 'Articles', 'Validation'];
  step = signal(0); busy = signal(false);
  customers = signal<any[]>([]); variants = signal<any[]>([]); error = signal('');
  customerId = ''; requiredDate = ''; notes = ''; filter = '';
  lines: any[] = [{ productVariantId: '', quantity: 1, customizationNotes: '' }];
  shown = computed(() => { const f = this.filter.toLowerCase(); return this.customers().filter(c => !f || (c.displayName + c.customerCode).toLowerCase().includes(f)); });
  ngOnInit() {
    this.api.get('/api/customers', { size: 200 }).subscribe(p => this.customers.set(p.content ?? p));
    this.api.get('/api/product-variants', { size: 200 }).subscribe(p => this.variants.set(p.content ?? p));
  }
  shownNow() { const f = this.filter.toLowerCase(); return this.customers().filter(c => !f || (c.displayName + c.customerCode).toLowerCase().includes(f)); }
  valid() { return this.lines.filter(l => l.productVariantId && Number(l.quantity) > 0); }
  totalQty() { return this.valid().reduce((a, l) => a + Number(l.quantity), 0); }
  customerName() { return this.customers().find(c => c.id === this.customerId)?.displayName ?? '—'; }
  skuOf(id: string) { return this.variants().find(v => v.id === id)?.sku ?? id; }
  next() {
    this.error.set('');
    if (this.step() === 0 && !this.customerId) { this.error.set('Choisissez un client.'); return; }
    if (this.step() === 1 && !this.valid().length) { this.error.set('Ajoutez au moins une ligne avec variante et quantité > 0.'); return; }
    this.step.update(s => s + 1);
  }
  back() { this.error.set(''); this.step.update(s => s - 1); }
  save(kind: 'order' | 'quote') {
    if (this.busy()) return;
    const items = this.valid().map(l => ({ productVariantId: l.productVariantId, quantity: Number(l.quantity), customizationNotes: l.customizationNotes || null }));
    const base: any = { customerId: this.customerId, notes: this.notes || null };
    this.busy.set(true);
    const done = { error: (e: any) => { this.busy.set(false); this.error.set(errorText(e)); } };
    if (kind === 'order') {
      this.api.post('/api/orders', { ...base, requiredDate: this.requiredDate || null, items }).subscribe({ next: (o: any) => this.router.navigate(['/orders', o.order?.id ?? o.id]), ...done });
    } else {
      this.api.post('/api/quotes', { ...base, validUntil: this.requiredDate || null, lines: items }).subscribe({ next: () => this.router.navigate(['/quotes']), ...done });
    }
  }
}
