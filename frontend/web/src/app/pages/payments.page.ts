import { Component, inject, OnInit, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ApiService, errorText } from '../api.service';
import { AuthService } from '../auth.service';

const METHOD: Record<string, string> = { TEST_CARD: 'Carte test', COD: 'À la livraison', BANK_TRANSFER: 'Virement', YOUCANPAY: 'YouCan Pay', PAYPAL: 'PayPal', CMI: 'CMI' };
const STATUS: Record<string, string> = { REQUIRES_PAYMENT: 'À payer', SUCCEEDED: 'Payée', FAILED: 'Refusée', REFUNDED: 'Remboursée' };

@Component({
  selector: 'pf-payments', standalone: true, imports: [DatePipe, FormsModule],
  styles: [`.tools { display:flex; gap:8px; flex-wrap:wrap; margin:12px 0; } .tools select { max-width:200px; }
    .smtp { background:var(--surface); border:1px solid var(--line); border-radius:12px; padding:14px 16px; margin-top:20px; max-width:520px; }
    .smtp .row { display:flex; gap:8px; margin-top:8px; } .sub { color:var(--text2); font-size:12px; } .acts { display:flex; gap:6px; justify-content:flex-end; flex-wrap:wrap; }`],
  template: `<div class="row" style="justify-content:space-between"><h1>Paiements</h1></div>
  <div class="sub">{{ shown().length }} paiement(s) · encaissé : {{ total() }} MAD</div>
  <div class="tools">
    <select [(ngModel)]="fStatus" aria-label="Filtrer par statut"><option value="">Tous les statuts</option>@for (s of statuses; track s) { <option [value]="s">{{ st(s) }}</option> }</select>
    <select [(ngModel)]="fMethod" aria-label="Filtrer par méthode"><option value="">Toutes les méthodes</option>@for (m of methods; track m) { <option [value]="m">{{ me(m) }}</option> }</select>
  </div>
  @if (error()) { <div class="error" role="alert">{{ error() }}</div> }
  @if (msg()) { <div class="card" role="status">{{ msg() }}</div> }
  <div class="card" style="padding:0;overflow:auto"><table>
    <thead><tr><th>Date</th><th>Commande</th><th>Client</th><th>Méthode</th><th>Carte</th><th>Montant</th><th>Statut</th><th>Reçu envoyé à</th><th></th></tr></thead>
    <tbody>
    @for (p of shown(); track p.id) {
      <tr><td>{{ p.createdAt | date:'dd/MM/yyyy HH:mm' }}</td><td><b>{{ p.orderNumber }}</b></td><td>{{ cust(p.customerId) }}</td>
        <td>{{ me(p.method) }}</td><td>{{ p.cardLast4 ? (p.cardBrand || 'Carte') + ' •••• ' + p.cardLast4 : '—' }}</td>
        <td>{{ p.amount }} {{ p.currency }}</td>
        <td><span class="badge" [class.ok]="p.status==='SUCCEEDED'" [class.bad]="p.status==='FAILED'" [class.warn]="p.status==='REQUIRES_PAYMENT'||p.status==='REFUNDED'" [title]="p.failureReason">{{ st(p.status) }}</span>
          @if (p.failureReason) { <div class="sub">{{ p.failureReason }}</div> }</td>
        <td class="sub">{{ p.receiptEmail || '—' }}</td>
        <td><div class="acts">
          @if (p.status==='REQUIRES_PAYMENT' && p.method==='COD') { <button (click)="act(p,'collect')">Encaisser</button> }
          @if (p.status==='REQUIRES_PAYMENT' && p.method==='BANK_TRANSFER') { <button (click)="act(p,'validate-transfer')">Virement reçu</button><button class="danger" (click)="act(p,'reject-transfer')">Non reçu</button> }
          @if (p.status==='SUCCEEDED') { <button class="danger" (click)="act(p,'refund')">Rembourser</button> }
        </div></td></tr>
    } @empty { <tr><td colspan="9" class="sub" style="padding:16px">Aucun paiement pour ces filtres.</td></tr> }
    </tbody></table></div>
  @if (auth.hasAny('ADMIN')) {
    <div class="smtp"><b>Test SMTP</b><div class="sub">Envoie un vrai e-mail via le serveur SMTP configuré, pour vérifier que les reçus partiront.</div>
      <div class="row"><input type="email" placeholder="adresse@exemple.ma" [(ngModel)]="to" aria-label="Adresse de test" /><button (click)="test()" [disabled]="!to">Envoyer le test</button></div>
      @if (smtpMsg()) { <div class="sub" style="margin-top:8px" role="status">{{ smtpMsg() }}</div> }
    </div>
  }`,
})
export class PaymentsPage implements OnInit {
  private api = inject(ApiService); auth = inject(AuthService);
  rows = signal<any[]>([]); error = signal(''); msg = signal(''); smtpMsg = signal(''); names: Record<string, string> = {};
  fStatus = ''; fMethod = ''; to = '';
  statuses = Object.keys(STATUS); methods = Object.keys(METHOD);
  st = (s: string) => STATUS[s] ?? s; me = (m: string) => METHOD[m] ?? m; cust = (id: string) => this.names[id] ?? '—';
  shown = () => this.rows().filter(r => (!this.fStatus || r.status === this.fStatus) && (!this.fMethod || r.method === this.fMethod));
  total = () => this.rows().filter(r => r.status === 'SUCCEEDED').reduce((a, r) => a + Number(r.amount), 0).toFixed(2);
  ngOnInit() {
    this.api.get('/api/customers', { size: 200 }).subscribe({ next: (p: any) => { for (const c of (p.content ?? p)) this.names[c.id] = c.displayName; }, error: () => {} });
    this.load();
  }
  load() { this.api.get('/api/payments').subscribe({ next: (r: any) => { this.rows.set(r); this.error.set(''); }, error: e => this.error.set(errorText(e)) }); }
  act(p: any, what: string) {
    this.api.post(`/api/payments/${p.id}/${what}`, what === 'reject-transfer' ? {} : null).subscribe({ next: () => { this.msg.set('Paiement mis à jour : ' + p.orderNumber); this.load(); }, error: e => this.error.set(errorText(e)) });
  }
  test() { this.api.post('/api/payments/test-email', { to: this.to }).subscribe({ next: (r: any) => this.smtpMsg.set(r.sent ? '✓ E-mail de test envoyé à ' + this.to : 'Échec : le serveur SMTP a refusé ou n\'est pas joignable.'), error: e => this.smtpMsg.set(errorText(e)) }); }
}
