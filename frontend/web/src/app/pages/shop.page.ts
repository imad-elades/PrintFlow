import { Component, inject, OnInit, signal, computed } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { ApiService, errorText } from '../api.service';
import { GarmentComponent } from '../garment.component';
import { PHOTOS, PHOTO_BASE, contrastOn, SHAPES, CATEGORY_LABEL, PLACEMENTS, hexOf, unitPrice, discount } from '../garment';

interface CartLine { variantId: string; label: string; qty: number; unit: number; design: any; color: string; category: string; }

@Component({
  selector: 'pf-shop', standalone: true, imports: [FormsModule, GarmentComponent],
  styles: [`
    .shop { display:grid; grid-template-columns:minmax(0,1fr) 340px; gap:20px; align-items:start; }
    @media (max-width:980px) { .shop { grid-template-columns:1fr; } }
    .cats { display:flex; gap:8px; flex-wrap:wrap; margin-bottom:14px; }
    .cats button { background:var(--surface); color:var(--text); border:1px solid var(--line2); border-radius:999px; padding:6px 14px; transition:all .15s; }
    .cats button.on { background:var(--accent); color:#fff; border-color:var(--accent); }
    .grid { display:grid; grid-template-columns:repeat(auto-fill,minmax(160px,1fr)); gap:12px; }
    .pcard { background:var(--surface); border:1px solid var(--line); border-radius:10px; padding:10px; cursor:pointer; text-align:left; color:var(--text); transition:transform .18s, border-color .18s; }
    .pcard:hover { transform:translateY(-3px); border-color:var(--accent); } .pcard.on { border-color:var(--accent); outline:2px solid var(--accent-weak); }
    .pcard .thumb { height:170px; background:var(--surface2); border-radius:8px; transition:transform .25s; } .pcard:hover .thumb { transform:scale(1.04) rotate(-1.5deg); } .pcard b { display:block; margin-top:8px; } .pcard span { color:var(--text2); font-size:13px; }
    .studio { display:grid; grid-template-columns:260px 1fr; gap:16px; background:var(--surface); border:1px solid var(--line); border-radius:12px; padding:16px; margin:0 0 18px; animation:rise .25s ease; }
    @media (max-width:700px) { .studio { grid-template-columns:1fr; } }
    .stage { background:var(--surface2); border-radius:10px; display:flex; align-items:center; justify-content:center; padding:10px; align-self:start; } .stage pf-garment { width:100%; max-width:340px; }
    .opts { display:flex; flex-direction:column; gap:12px; } .opts label { font-size:12px; font-weight:600; color:var(--text2); display:block; margin-bottom:4px; }
    .sw { display:flex; gap:8px; flex-wrap:wrap; } .sw button { width:30px; height:30px; border-radius:50%; border:2px solid var(--line2); padding:0; transition:transform .15s; } .sw button.on { border-color:var(--accent); outline:2px solid var(--accent-weak); transform:scale(1.12); }
    .sizes { display:grid; grid-template-columns:repeat(auto-fill,minmax(70px,1fr)); gap:8px; } .sizes div span { display:block; font-size:12px; color:var(--text2); } .sizes input { width:100%; }
    .seg { display:flex; gap:6px; } .seg button { flex:1; background:var(--surface); color:var(--text); border:1px solid var(--line2); padding:5px; } .seg button.on { background:var(--accent-weak); color:var(--accent); border-color:var(--accent); }
    .price { display:flex; justify-content:space-between; align-items:baseline; border-top:1px solid var(--line); padding-top:10px; } .price b { font-size:22px; }
    .cart { background:var(--surface); border:1px solid var(--line); border-radius:12px; padding:14px; position:sticky; top:16px; }
    .cart li { list-style:none; display:flex; gap:10px; padding:8px 0; border-bottom:1px solid var(--line); align-items:center; } .cart ul { padding:0; margin:0 0 10px; }
    .cart li .cthumb { width:48px; height:52px; background:var(--surface2); border-radius:6px; flex:none; overflow:hidden; } .cart li div { flex:1; font-size:13px; } .cart .tot { display:flex; justify-content:space-between; font-size:18px; margin:10px 0; }
    .empty { color:var(--text2); text-align:center; padding:18px 6px; font-size:13px; } @keyframes rise { from { opacity:0; transform:translateY(8px) } to { opacity:1; transform:none } }
  `],
  template: `
  <h1>Boutique</h1>
  <p style="color:var(--text2);margin-top:-6px">Choisissez un article, personnalisez-le, vérifiez l'aperçu et commandez.</p>
  @if (error()) { <div class="error" role="alert">{{ error() }}</div> }
  @if (done()) { <div class="card" style="border-color:var(--ok);background:var(--ok-bg)">Commande <b>{{ done() }}</b> enregistrée. Suivez-la dans « Mes commandes ».</div> }
  <div class="shop"><div>
    @if (sel(); as p) {
    <div class="studio">
      <div class="stage">
        <pf-garment [category]="p.category" [color]="color()" [text]="text()" [textColor]="effText()" [font]="font()" [img]="imgUrl()" [dy]="dy()"/>
      </div>
      <div class="opts">
        <div><label>Couleur</label><div class="sw">@for (c of colors(); track c) { <button [style.background]="hex(c)" [class.on]="color() === c" [attr.aria-label]="c" [title]="c" (click)="color.set(c)"></button> }</div><small style="color:var(--text2)">{{ color() }}. {{ note() }}</small></div>
        <div><label>Texte (max 24 caractères)</label><input maxlength="24" [ngModel]="text()" (ngModelChange)="text.set($event)" placeholder="Votre texte"></div>
        <div class="seg"><button [class.on]="font()==='Georgia, serif'" (click)="font.set('Georgia, serif')">Serif</button><button [class.on]="font()==='Arial, sans-serif'" (click)="font.set('Arial, sans-serif')">Sans</button><button [class.on]="font()==='Courier New, monospace'" (click)="font.set('Courier New, monospace')">Mono</button>
          <input type="color" [ngModel]="textColor()" (ngModelChange)="textColor.set($event); manualText.set(true)" aria-label="Couleur du texte" style="width:44px;padding:2px"></div>
        <div><label>Logo / image (aperçu)</label><input type="file" accept="image/png,image/jpeg,image/svg+xml" (change)="onFile($event)"></div>
        <div><label>Emplacement</label><div class="seg">@for (k of placeKeys; track k) { <button [class.on]="place() === k" (click)="place.set(k)">{{ places[k].label }}</button> }</div></div>
        <div><label>Quantités par taille</label><div class="sizes">@for (v of sizesFor(color()); track v.id) { <div><span>{{ v.size }}</span><input type="number" min="0" max="999" [ngModel]="qty()[v.id] || 0" (ngModelChange)="setQty(v.id, $event)" [attr.aria-label]="'Quantité ' + v.size"></div> }</div></div>
        <div class="price"><span>{{ totalQty() }} pièce(s) · {{ discountPct() }}% remise volume</span><b>{{ studioTotal() }} MAD</b></div>
        <button [disabled]="!totalQty()" (click)="addToCart()">Ajouter au panier</button>
      </div>
    </div>
    }
    <div class="cats">
      <button [class.on]="!cat()" (click)="cat.set('')">Tout</button>
      @for (c of categories(); track c) { <button [class.on]="cat() === c" (click)="cat.set(c)">{{ label(c) }}</button> }
    </div>
    <div class="grid">
      @for (p of shown(); track p.id) {
        <button class="pcard" [class.on]="sel()?.id === p.id" (click)="pick(p)">
          <pf-garment class="thumb" [cover]="true" [category]="p.category" [color]="defColor(p.category)"/>
          <b>{{ p.name }}</b><span>{{ label(p.category) }} · dès {{ p.basePrice }} MAD</span>
        </button>
      } @empty { <div class="empty">Aucun article disponible.</div> }
    </div>

  </div>
  <aside class="cart" aria-label="Panier">
    <h3 style="margin-top:0">Panier</h3>
    <ul>
      @for (l of cart(); track $index) {
        <li><pf-garment class="cthumb" [cover]="true" [category]="l.category" [color]="l.color" [text]="l.design.text" [textColor]="l.design.textColor" [font]="l.design.font"/>
          <div><b>{{ l.label }}</b><br><span style="color:var(--text2)">{{ l.qty }} × {{ l.unit }} MAD</span></div>
          <button class="secondary" (click)="remove($index)" aria-label="Retirer">✕</button></li>
      } @empty { <div class="empty">Votre panier est vide.</div> }
    </ul>
    <div class="tot"><span>Total</span><b>{{ cartTotal() }} MAD</b></div>
    <label style="font-size:12px;font-weight:600">Livraison souhaitée</label><input type="date" [(ngModel)]="requiredDate" style="width:100%;margin-bottom:10px">
    <button style="width:100%" [disabled]="!cart().length || busy()" (click)="checkout()">Valider la commande</button>
    <p style="font-size:12px;color:var(--text2)">Après validation, payez en ligne (carte, YouCan Pay, PayPal, CMI), à la livraison ou par virement depuis la page Mes commandes.</p>
  </aside></div>`,
})
export class ShopPage implements OnInit {
  private api = inject(ApiService); private router = inject(Router);
  products = signal<any[]>([]); variants = signal<any[]>([]); sel = signal<any>(null); cat = signal('');
  color = signal(''); text = signal(''); font = signal('Arial, sans-serif'); textColor = signal('#ffffff'); place = signal('chest'); imgUrl = signal(''); imgName = signal('');
  qty = signal<Record<string, number>>({}); cart = signal<CartLine[]>(JSON.parse(localStorage.getItem('pf_cart') || '[]'));
  error = signal(''); done = signal(''); busy = signal(false); requiredDate = '';
  manualText = signal(false);
  effText = () => this.manualText() ? this.textColor() : contrastOn(hexOf(PHOTOS[this.sel()?.category]?.tint ? this.color() : (PHOTO_BASE[this.sel()?.category] ?? this.color())));
  places = PLACEMENTS; placeKeys = Object.keys(PLACEMENTS);
  categories = computed(() => [...new Set(this.products().map(p => p.category))]);
  shown = computed(() => this.products().filter(p => !this.cat() || p.category === this.cat()));
  colors = computed(() => [...new Set(this.variants().map(v => v.color))]);
  shape = (c: string) => SHAPES[c] ?? SHAPES['TSHIRT']; label = (c: string) => CATEGORY_LABEL[c] ?? c; hex = hexOf;
  zone = (p: any) => this.shape(p.category).zone; dy = () => PLACEMENTS[this.place()].dy;
  fontSize = () => Math.max(9, Math.min(20, 130 / Math.max(this.text().length, 6) * 1.5));
  totalQty = computed(() => Object.values(this.qty()).reduce((a, b) => a + (+b || 0), 0));
  discountPct = computed(() => discount(this.totalQty()) * 100);
  studioTotal = computed(() => this.variants().reduce((s, v) => s + (this.qty()[v.id] || 0) * unitPrice(+this.sel().basePrice, +(v.extraPrice || 0), this.totalQty()), 0).toFixed(2));
  cartTotal = computed(() => this.cart().reduce((s, l) => s + l.qty * l.unit, 0).toFixed(2));

  note = () => { const c = this.sel()?.category; return c && !PHOTOS[c]?.tint && PHOTO_BASE[c] ? `La photo montre la base ${PHOTO_BASE[c].toLowerCase()}; la couleur choisie est confirmée à la commande.` : ''; };
  ngOnInit() { this.api.get('/api/products', { size: 100, active: true }).subscribe({ next: (r: any) => this.products.set((r.content ?? r).filter((p: any) => p.active !== false)), error: e => this.error.set(errorText(e)) }); }
  pick(p: any) {
    this.sel.set(p); this.qty.set({}); this.error.set(''); this.done.set('');
    this.api.get(`/api/products/${p.id}/variants`, { size: 100 }).subscribe({ next: (r: any) => { const v = (r.content ?? r).filter((x: any) => x.active !== false); this.variants.set(v); this.color.set(v[0]?.color ?? ''); setTimeout(() => document.querySelector('.studio')?.scrollIntoView({ behavior: 'smooth', block: 'start' }), 80); }, error: e => this.error.set(errorText(e)) });
  }
  defColor(c: string) { return ({ CAP: 'Marine', TOTE: 'Beige', FABRIC: 'Beige', HOODIE: 'Gris', WORKWEAR: 'Marine', POLO: 'Rouge', TSHIRT: 'Bleu' } as any)[c] ?? 'Blanc'; }
  sizesFor(c: string) { return this.variants().filter(v => v.color === c); }
  setQty(id: string, v: any) { this.qty.update(q => ({ ...q, [id]: Math.max(0, Math.min(999, Math.floor(+v || 0))) })); }
  onFile(e: Event) {
    const f = (e.target as HTMLInputElement).files?.[0]; if (!f) return;
    if (f.size > 2_000_000) { this.error.set('Image trop lourde (max 2 Mo).'); return; }
    const r = new FileReader(); r.onload = () => { this.imgUrl.set(String(r.result)); this.imgName.set(f.name); }; r.readAsDataURL(f);
  }
  design() { return { text: this.text(), font: this.font(), textColor: this.effText(), placement: this.place(), image: this.imgName() || null }; }
  addToCart() {
    const p = this.sel(); const tq = this.totalQty(); const lines: CartLine[] = [];
    for (const v of this.variants()) { const q = this.qty()[v.id] || 0; if (q > 0) lines.push({ variantId: v.id, label: `${p.name} ${v.color} ${v.size}`, qty: q, unit: unitPrice(+p.basePrice, +(v.extraPrice || 0), tq), design: this.design(), color: v.color, category: p.category }); }
    this.cart.update(c => [...c, ...lines]); this.persist(); this.qty.set({});
  }
  remove(i: number) { this.cart.update(c => c.filter((_, j) => j !== i)); this.persist(); }
  persist() { localStorage.setItem('pf_cart', JSON.stringify(this.cart())); }
  checkout() {
    this.busy.set(true); this.error.set('');
    const items = this.cart().map(l => ({ productVariantId: l.variantId, quantity: l.qty, customizationNotes: 'DESIGN ' + JSON.stringify(l.design) }));
    this.api.post('/api/orders/mine', { requiredDate: this.requiredDate || null, notes: 'Commande boutique', items }).subscribe({
      next: (o: any) => { this.done.set(o.order?.orderNumber ?? ''); this.cart.set([]); this.persist(); this.busy.set(false); },
      error: e => { this.error.set(errorText(e)); this.busy.set(false); } });
  }
}
