import { Component, EventEmitter, Input, OnInit, Output, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorText } from '../api.service';

/** Card payment panel. TEST mode: the simulator accepts only test cards, so no real money moves and a real card is refused. */
@Component({
  selector: 'pf-pay', standalone: true, imports: [FormsModule],
  styles: [`.box { background:var(--surface); border:1px solid var(--line); border-radius:14px; padding:18px; box-shadow:var(--shadow); max-width:460px; animation:rise .25s ease; }
    .g { display:grid; grid-template-columns:1fr 1fr 1fr; gap:10px; } .g .w { grid-column:1/-1; } .t { display:flex; justify-content:space-between; align-items:baseline; gap:10px; flex-wrap:wrap; margin-bottom:12px; } .t b:first-child { min-width:0; overflow-wrap:anywhere; } .t b:last-child { white-space:nowrap; }
    .test { font-size:12px; color:var(--text2); background:var(--surface2); border-radius:8px; padding:8px 10px; margin:10px 0; } .test code { font-weight:600; color:var(--text); cursor:pointer; }
    .ok { color:var(--ok); background:var(--ok-bg); border-radius:8px; padding:10px 12px; font-weight:600; } label { font-size:12px; font-weight:600; }
    .mrow { display:flex; flex-wrap:wrap; gap:8px; margin-top:4px; } .m { padding:8px 12px; border:1.5px solid var(--line); border-radius:10px; background:var(--surface2); color:var(--text); font-weight:600; font-size:13px; cursor:pointer; }
    .m.sel { border-color:var(--accent); background:var(--accent); color:#fff; }`],
  template: `<div class="box">
    @if (status() === 'SUCCEEDED') { <div class="ok">✓ Paiement accepté : {{ amount }} MAD. Un reçu est envoyé par e-mail.</div> }
    @else if (done()) { <div class="ok">✓ {{ done() }}</div> }
    @else {
      <div class="t"><b>Paiement de la commande {{ orderNumber }}</b><b>{{ amount }} MAD</b></div>
      @if (methods().length > 1) {
        <div class="mrow" role="radiogroup" aria-label="Méthode de paiement">
          @for (m of methods(); track m.code) { <button type="button" class="m" [class.sel]="method() === m.code" (click)="pick(m.code)">{{ m.label }}</button> }
        </div>
        @if (hint()) { <p class="muted" style="font-size:12px;margin:6px 0 0">{{ hint() }}</p> }
      }
      @if (error()) { <div class="error" role="alert">{{ error() }}</div> }
      @if (method() === 'COD' || method() === 'BANK_TRANSFER') {
        @if (method() === 'BANK_TRANSFER' && rib()) { <div class="test">Virement à effectuer sur le RIB : <code>{{ rib() }}</code><br>Indiquez le numéro de commande {{ orderNumber }} en référence.</div> }
        <button style="width:100%;margin-top:12px" [disabled]="busy()" (click)="confirmOffline()">{{ confirmLabel() }}</button>
      } @else if (method() === 'PAYPAL') {
        <p class="muted" style="font-size:12px;margin:6px 0 0">Vous serez redirigé vers PayPal pour approuver le paiement, puis ramené ici. PayPal ne prend pas en charge le MAD : le montant est converti en EUR au taux configuré par la boutique.</p>
        <button style="width:100%;margin-top:12px" [disabled]="busy()" (click)="startPaypal()">{{ busy() ? 'Redirection vers PayPal…' : 'Payer avec PayPal' }}</button>
      } @else if (method() === 'CMI') {
        <p class="muted" style="font-size:12px;margin:6px 0 0">Vous serez redirigé vers la page sécurisée du CMI (3-D Secure) pour saisir votre carte, puis ramené ici.</p>
        <button style="width:100%;margin-top:12px" [disabled]="busy()" (click)="startCmi()">{{ busy() ? 'Redirection vers le CMI…' : 'Payer par carte (CMI)' }}</button>
      } @else if (method() === 'YOUCANPAY') {
        <div id="yp-form" style="margin-top:10px"></div>
        @if (ypReady()) { <button style="width:100%;margin-top:12px" [disabled]="busy()" (click)="confirmYoucan()">{{ busy() ? 'Paiement…' : 'Payer ' + amount + ' MAD' }}</button> }
        @else if (!busy() && !error()) { <p class="muted" style="font-size:12px;margin:6px 0 0">Chargement du formulaire sécurisé YouCan Pay…</p> }
      } @else {
      @if (mode() === 'test') { <div class="test">Mode test, aucun argent réel. Carte valide : <code (click)="num='4242 4242 4242 4242'">4242 4242 4242 4242</code> · refusée : <code (click)="num='4000 0000 0000 0002'">4000 0000 0000 0002</code> (date future, CVC 123)</div> }
      <div class="g">
        <div class="w"><label>Numéro de carte</label><input [(ngModel)]="num" inputmode="numeric" autocomplete="cc-number" placeholder="4242 4242 4242 4242"></div>
        <div><label>Mois</label><input type="number" [(ngModel)]="mm" min="1" max="12"></div><div><label>Année</label><input type="number" [(ngModel)]="yy"></div><div><label>CVC</label><input [(ngModel)]="cvc" inputmode="numeric" maxlength="4"></div>
        <div class="w"><label>E-mail du reçu</label><input type="email" [(ngModel)]="email" placeholder="vous@exemple.com"></div>
      </div>
      <button style="width:100%;margin-top:12px" [disabled]="busy()" (click)="pay()">{{ busy() ? 'Paiement…' : 'Payer ' + amount + ' MAD' }}</button>
      }
    }
  </div>`,
})
export class PayComponent implements OnInit {
  private api = inject(ApiService);
  @Input({ required: true }) orderId!: string; @Input() orderNumber = ''; @Input() amount: number | string = 0;
  @Output() paid = new EventEmitter<void>();
  num = ''; mm = 12; yy = new Date().getFullYear() + 2; cvc = '123'; email = '';
  status = signal(''); error = signal(''); busy = signal(false); mode = signal('test'); done = signal('');
  methods = signal<{ code: string; label: string; hint: string; rib?: string }[]>([]); method = signal('TEST_CARD'); rib = signal('');
  private pid = '';
  ngOnInit() { this.api.get('/api/payments/config').subscribe({ next: (c: any) => { this.mode.set(c.mode);
    const ms = (c.methods ?? []);   // every configured method has a UI: card(test), COD, transfer, PayPal redirect, CMI redirect, YouCan Pay yp.js form
    this.methods.set(ms);
    if (ms.length) this.method.set(ms[0].code);
    const t = ms.find((m: any) => m.code === 'BANK_TRANSFER'); if (t?.rib) this.rib.set(t.rib); }, error: () => {} }); }
  hint() { return this.methods().find(m => m.code === this.method())?.hint ?? ''; }
  confirmLabel() {
    if (this.busy()) return 'Validation…';
    return this.method() === 'COD' ? 'Confirmer la commande (paiement à la livraison)' : 'J’ai effectué le virement';
  }
  confirmOffline() {
    this.busy.set(true); this.error.set('');
    this.api.post('/api/payments/intents', { orderId: this.orderId, method: this.method() }).subscribe({
      next: () => { this.busy.set(false); this.done.set(this.method() === 'COD'
        ? 'Commande confirmée. Vous payez ' + this.amount + ' MAD en espèces à la livraison.'
        : 'Commande enregistrée. Elle sera confirmée dès réception de votre virement de ' + this.amount + ' MAD.'); this.paid.emit(); },
      error: e => { this.busy.set(false); this.error.set(errorText(e)); } });
  }
  startPaypal() {
    this.busy.set(true); this.error.set('');
    this.api.post('/api/payments/intents', { orderId: this.orderId, method: 'PAYPAL' }).subscribe({
      next: (p: any) => this.api.post(`/api/payments/${p.id}/paypal-order`, {}).subscribe({
        next: (r: any) => { window.location.href = r.approveUrl; },
        error: e => { this.busy.set(false); this.error.set(errorText(e)); } }),
      error: e => { this.busy.set(false); this.error.set(errorText(e)); } });
  }
  startCmi() {
    this.busy.set(true); this.error.set('');
    this.api.post('/api/payments/intents', { orderId: this.orderId, method: 'CMI' }).subscribe({
      next: (p: any) => this.api.post(`/api/payments/${p.id}/cmi-session`, {}).subscribe({
        next: (r: any) => {
          const form = document.createElement('form');
          form.method = 'POST'; form.action = r.gatewayUrl; form.style.display = 'none';
          for (const [k, v] of Object.entries(r.fields as Record<string, string>)) {
            const i = document.createElement('input'); i.type = 'hidden'; i.name = k; i.value = v; form.appendChild(i);
          }
          document.body.appendChild(form); form.submit();   // full-page POST to the CMI hosted 3-D Secure page
        },
        error: e => { this.busy.set(false); this.error.set(errorText(e)); } }),
      error: e => { this.busy.set(false); this.error.set(errorText(e)); } });
  }
  pick(code: string) { this.method.set(code); this.ypReady.set(false); this.ypEl = null;
    if (code === 'YOUCANPAY') setTimeout(() => this.startYoucan()); }   // let #yp-form render before mount()
  private ypEl: any = null; ypReady = signal(false); private ypScript: Promise<any> | null = null;
  /** Loads https://youcanpay.com/yp.js once (official CDN, defines window.yp). Sandbox mode comes from the pub_sandbox_ key itself. */
  private loadYp(): Promise<any> {
    if ((window as any).yp) return Promise.resolve((window as any).yp);
    if (!this.ypScript) this.ypScript = new Promise((res, rej) => {
      const s = document.createElement('script');
      s.src = 'https://youcanpay.com/yp.js';
      s.onload = () => res((window as any).yp);
      s.onerror = () => { this.ypScript = null; rej(new Error('cdn injoignable')); };
      document.head.appendChild(s);
    });
    return this.ypScript;
  }
  async startYoucan() {
    if (this.busy()) return;
    this.busy.set(true); this.error.set('');
    this.api.post('/api/payments/intents', { orderId: this.orderId, method: 'YOUCANPAY' }).subscribe({
      next: (p: any) => this.api.get(`/api/payments/${p.id}/youcanpay-session`).subscribe({
        next: async (s: any) => {
          try {
            const yp = await this.loadYp();
            this.ypEl = yp(s.publicKey, { locale: 'fr' }).elements({ token: s.token, container: '#yp-form' });
            await this.ypEl.mount();
            this.ypReady.set(true); this.busy.set(false);
          } catch (e: any) { this.busy.set(false); this.error.set("Le formulaire YouCan Pay n'a pas pu être chargé : " + (e?.message || e)); }
        },
        error: e => { this.busy.set(false); this.error.set(errorText(e)); } }),
      error: e => { this.busy.set(false); this.error.set(errorText(e)); } });
  }
  /** confirm() never rejects (per the official yp.js docs): check result.status. Handles 3-D Secure (modal in sandbox). */
  async confirmYoucan() {
    if (!this.ypEl) return;
    this.busy.set(true); this.error.set('');
    try {
      const r = await this.ypEl.confirm();
      this.busy.set(false);
      if (r.status === 'succeeded') { this.status.set('SUCCEEDED'); this.paid.emit(); }
      else this.error.set(r.error?.message || 'Paiement refusé');
    } catch { this.busy.set(false); this.error.set('Erreur de paiement'); }
  }
  pay() {
    this.busy.set(true); this.error.set('');
    const run = (id: string) => this.api.post(`/api/payments/${id}/pay`, { cardNumber: this.num, expMonth: +this.mm, expYear: +this.yy, cvc: this.cvc, email: this.email || null }).subscribe({
      next: (r: any) => { this.busy.set(false);
        if (r.status === 'SUCCEEDED') { this.status.set('SUCCEEDED'); this.paid.emit(); }
        else { this.error.set(r.failureReason || 'Paiement refusé'); this.api.post(`/api/payments/${id}/retry`).subscribe({ error: () => {} }); } },
      error: e => { this.busy.set(false); this.error.set(errorText(e)); } });
    if (this.pid) { run(this.pid); return; }
    this.api.post('/api/payments/intents', { orderId: this.orderId, method: 'TEST_CARD' }).subscribe({ next: (p: any) => { this.pid = p.id; run(p.id); }, error: e => { this.busy.set(false); this.error.set(errorText(e)); } });
  }
}
