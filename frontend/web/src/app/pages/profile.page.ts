import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { ApiService, errorText } from '../api.service';
import { AuthService } from '../auth.service';

const PHONE = /^[0-9+()\-. ]*$/;
const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;

/** My profile: contact details and photo of the signed-in user (any role). Mirrors the server rules; the server stays the authority. */
@Component({
  selector: 'pf-profile', standalone: true, imports: [FormsModule],
  template: `
  <h1>Mon profil</h1>
  <p class="muted">{{ auth.username }}</p>
  @if (msg()) { <div class="card" role="status">{{ msg() }}</div> }
  <div class="card">
    <div class="row" style="align-items:center;gap:16px">
      @if (photo()) { <img [src]="photo()" alt="Photo de profil" width="96" height="96" style="border-radius:50%;object-fit:cover"> }
      @else { <div aria-hidden="true" style="width:96px;height:96px;border-radius:50%;background:var(--accent,#e8590c);color:#fff;display:flex;align-items:center;justify-content:center;font-size:30px;font-weight:700">{{ initials() }}</div> }
      <div>
        <label class="secondary" style="cursor:pointer">{{ photo() ? 'Changer la photo' : 'Ajouter une photo' }}
          <input type="file" accept="image/jpeg,image/png,image/webp" (change)="pick($event)" style="display:none" aria-label="Choisir une photo de profil"></label>
        @if (photo()) { <button class="secondary" (click)="removePhoto()">Supprimer la photo</button> }
        <div class="muted">JPEG, PNG ou WebP, 512 Ko maximum.</div>
      </div>
    </div>
  </div>
  <div class="card">
    <label>Nom affiché <input [(ngModel)]="form.displayName" maxlength="120"></label>
    <label>Téléphone <input [(ngModel)]="form.phone" maxlength="40" inputmode="tel"></label>
    @if (errs().phone) { <div class="error">{{ errs().phone }}</div> }
    <label>E-mail de contact <input [(ngModel)]="form.contactEmail" maxlength="255" type="email"></label>
    @if (errs().contactEmail) { <div class="error">{{ errs().contactEmail }}</div> }
    <label>Fonction <input [(ngModel)]="form.jobTitle" maxlength="120"></label>
    <button (click)="save()">Enregistrer</button>
  </div>`,
})
export class ProfilePage implements OnInit, OnDestroy {
  private api = inject(ApiService); private http = inject(HttpClient); auth = inject(AuthService);
  form = { displayName: '', phone: '', jobTitle: '', contactEmail: '' };
  msg = signal(''); photo = signal<string | null>(null); errs = signal<Record<string, string>>({});
  initials() {
    const w = (this.form.displayName || this.auth.username || '?').trim().split(/\s+/).slice(0, 2);
    return w.map(x => x[0]?.toUpperCase() ?? '').join('') || '?';
  }
  ngOnInit() { this.load(); }
  ngOnDestroy() { this.revoke(); }
  private revoke() { const u = this.photo(); if (u) URL.revokeObjectURL(u); }
  private apply(p: any) {
    this.form = { displayName: p.displayName ?? '', phone: p.phone ?? '', jobTitle: p.jobTitle ?? '', contactEmail: p.contactEmail ?? '' };
    this.revoke(); this.photo.set(null);
    if (p.hasPhoto) this.http.get('/api/profile/me/photo', { responseType: 'blob' }).subscribe({ next: b => this.photo.set(URL.createObjectURL(b)), error: () => {} });
  }
  load() { this.api.get('/api/profile/me').subscribe({ next: p => this.apply(p), error: e => this.msg.set(errorText(e)) }); }
  save() {
    const e: Record<string, string> = {};
    if (this.form.phone && !PHONE.test(this.form.phone)) e['phone'] = 'Numéro invalide (chiffres, +, espaces, tirets).';
    if (this.form.contactEmail && !EMAIL.test(this.form.contactEmail)) e['contactEmail'] = 'E-mail invalide.';
    this.errs.set(e); if (Object.keys(e).length) return;
    this.api.put('/api/profile/me', this.form).subscribe({ next: p => { this.apply(p); this.msg.set('Profil enregistré.'); }, error: er => this.msg.set(errorText(er)) });
  }
  pick(ev: Event) {
    const f = (ev.target as HTMLInputElement).files?.[0]; if (!f) return;
    if (f.size > 512 * 1024) { this.msg.set('Photo trop lourde (512 Ko maximum).'); return; }
    const fd = new FormData(); fd.append('file', f);
    this.http.put('/api/profile/me/photo', fd).subscribe({ next: (p: any) => { this.apply(p); this.msg.set('Photo mise à jour.'); }, error: er => this.msg.set(errorText(er)) });
  }
  removePhoto() { this.api.delete('/api/profile/me/photo').subscribe({ next: (p: any) => { this.apply(p); this.msg.set('Photo supprimée.'); }, error: er => this.msg.set(errorText(er)) }); }
}
