import { Component, inject, OnInit, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { ActivatedRoute } from '@angular/router';
import { ApiService, errorText } from '../api.service';
import { PayComponent } from './pay.component';

const STEPS = ['DRAFT', 'CONFIRMED', 'IN_PRODUCTION', 'QUALITY_CHECK', 'READY', 'SHIPPED', 'DELIVERED'];
const LABEL: Record<string, string> = { DRAFT: 'Reçue', CONFIRMED: 'Confirmée', IN_PRODUCTION: 'En fabrication', QUALITY_CHECK: 'Contrôle qualité', READY: 'Prête', SHIPPED: 'Expédiée', DELIVERED: 'Livrée', CANCELLED: 'Annulée' };

@Component({
  selector: 'pf-my-orders', standalone: true, imports: [DatePipe, PayComponent],
  styles: [`.o { background:var(--surface); border:1px solid var(--line); border-radius:12px; padding:14px 16px; margin-bottom:12px; animation:rise .25s ease; }
    .tl { display:flex; gap:4px; margin-top:12px; } .tl i { flex:1; height:6px; border-radius:3px; background:var(--line); transition:background .3s; } .tl i.d { background:var(--accent); }
    .h { display:flex; justify-content:space-between; align-items:baseline; } .s { color:var(--text2); font-size:13px; margin-top:4px; } @keyframes rise { from { opacity:0; transform:translateY(8px) } to { opacity:1; transform:none } }`],
  template: `<h1>Mes commandes</h1>
  @if (error()) { <div class="error" role="alert">{{ error() }}</div> }
  @if (ppMsg()) { <div class="o" role="status" style="font-weight:600" [style.color]="ppOk() ? 'var(--ok)' : 'var(--bad)'">{{ ppMsg() }}</div> }
  @for (o of orders(); track o.id) {
    <div class="o"><div class="h"><b>{{ o.orderNumber }}</b><b>{{ o.totalAmount }} MAD</b></div>
      <div class="s">{{ label(o.status) }} · créée le {{ o.createdAt | date:'dd/MM/yyyy' }}</div>
      @if (o.status !== 'CANCELLED') {
        @if (paid(o.id)) { <div class="s" style="color:var(--ok);font-weight:600">✓ Payée</div> }
        @else if (payFor() === o.id) { <div style="margin-top:12px"><pf-pay [orderId]="o.id" [orderNumber]="o.orderNumber" [amount]="o.totalAmount" (paid)="loadPay()" /></div> }
        @else { <div style="margin-top:10px"><button (click)="payFor.set(o.id)">Payer {{ o.totalAmount }} MAD</button></div> }
      }
      @if (o.status === 'CANCELLED') { <div class="s" style="color:var(--bad)">Commande annulée</div> }
      @else { <div class="tl" [attr.aria-label]="label(o.status)">@for (s of steps; track s; let i = $index) { <i [class.d]="i <= idx(o.status)" [title]="label(s)"></i> }</div> }
    </div>
  } @empty { <div class="card">Aucune commande pour l'instant. Rendez-vous dans la Boutique.</div> }`,
})
export class MyOrdersPage implements OnInit {
  private api = inject(ApiService); private route = inject(ActivatedRoute); orders = signal<any[]>([]); error = signal(''); steps = STEPS; payFor = signal(''); paidIds = signal<Set<string>>(new Set()); paid = (id: string) => this.paidIds().has(id);
  ppMsg = signal(''); ppOk = signal(false);
  label = (s: string) => LABEL[s] ?? s; idx = (s: string) => STEPS.indexOf(s);
  loadPay() { this.api.get('/api/payments/mine').subscribe({ next: (r: any) => this.paidIds.set(new Set((r as any[]).filter(p => p.status === 'SUCCEEDED').map(p => p.orderId))), error: () => {} }); }
  ngOnInit() { this.loadPay(); this.api.get('/api/orders/mine', { size: 50 }).subscribe({ next: (r: any) => this.orders.set(r.content ?? r), error: e => this.error.set(e?.status === 404 ? 'Aucun profil client lié à ce compte : la liste « Mes commandes » concerne les comptes clients. Utilisez « Commandes » pour le back-office.' : errorText(e)) });
    // PayPal return: the buyer comes back from the approval page; the capture call is the authoritative confirmation.
    const q = this.route.snapshot.queryParams;
    if (q['paypal'] === 'return' && q['payment']) {
      this.api.post(`/api/payments/${q['payment']}/paypal-capture`, {}).subscribe({
        next: (r: any) => { this.ppOk.set(r.status === 'SUCCEEDED');
          this.ppMsg.set(r.status === 'SUCCEEDED' ? '✓ Paiement PayPal confirmé. Un reçu est envoyé par e-mail.' : 'Paiement PayPal non confirmé : ' + (r.failureReason || r.status));
          this.loadPay(); },
        error: e => { this.ppOk.set(false); this.ppMsg.set(errorText(e)); } });
    } else if (q['paypal'] === 'cancel') { this.ppOk.set(false); this.ppMsg.set('Paiement PayPal annulé. Vous pouvez réessayer quand vous voulez.'); } }
}
