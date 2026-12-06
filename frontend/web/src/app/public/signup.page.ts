import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpClient } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth.service';
import { ThemeToggleComponent } from './theme-toggle.component';

/** Public account creation (customer). Posts to /api/public/register; the server creates the account with the CUSTOMER role only. */
@Component({
  selector: 'pf-signup', standalone: true, imports: [FormsModule, RouterLink, ThemeToggleComponent],
  styles: [`
    :host { display:block; min-height:100vh; background:var(--bg); color:var(--text); }
    .split { display:grid; grid-template-columns:minmax(0,5fr) minmax(0,6fr); min-height:100vh; }
    .side { background:var(--ink); color:#fffdf9; padding:40px 48px; display:flex; flex-direction:column; gap:28px; position:relative; overflow:hidden; }
    .side::after { content:''; position:absolute; inset:auto -80px -80px auto; width:320px; height:320px; border-radius:50%; background:radial-gradient(circle,#e8590c55,transparent 70%); }
    .logo { display:flex; align-items:center; gap:10px; font:700 18px 'Inter Variable',sans-serif; color:#fffdf9; text-decoration:none !important; } .logo svg { width:26px; height:26px; stroke:#ffb199; fill:none; stroke-width:1.7; stroke-linecap:round; stroke-linejoin:round; }
    .side h2 { font:600 34px/1.1 'Fraunces',serif !important; letter-spacing:-.02em; margin:24px 0 0; color:#fffdf9; } .side ul { list-style:none; padding:0; margin:0; display:grid; gap:16px; }
    .side li { display:grid; grid-template-columns:34px 1fr; gap:12px; color:#d8d0c3; line-height:1.45; } .side li b { color:#fff; display:block; } .side li i { width:34px; height:34px; border-radius:10px; background:#ffffff14; display:grid; place-items:center; font-style:normal; font-weight:700; color:#ffb199; }
    .main { padding:32px 40px 56px; display:flex; flex-direction:column; } .topbar { display:flex; justify-content:space-between; align-items:center; gap:12px; margin-bottom:24px; font-size:14px; color:var(--text2); }
    form { max-width:520px; width:100%; margin:auto 0; display:grid; gap:16px; } h1.t { font:600 32px 'Fraunces',serif !important; margin:0 0 2px; letter-spacing:-.02em; } .muted { color:var(--text2); margin:0 0 6px; }
    .two { display:grid; grid-template-columns:1fr 1fr; gap:14px; } .seg { display:grid; grid-template-columns:1fr 1fr; gap:8px; } .seg label { margin:0; border:1px solid var(--line2); border-radius:10px; padding:12px; cursor:pointer; display:flex; gap:8px; align-items:center; font-weight:600; font-size:14px; color:var(--text); background:var(--surface); } .seg label.on { border-color:var(--accent); background:var(--accent-weak); } .seg input { width:auto; }
    .hp { position:absolute; left:-9999px; width:1px; height:1px; overflow:hidden; }
    .meter { display:grid; grid-template-columns:repeat(5,1fr); gap:4px; margin-top:8px; } .meter i { height:4px; border-radius:2px; background:var(--line2); transition:background .2s; } .meter i.on { background:var(--accent); } .meter.full i.on { background:var(--ok); }
    .rules { display:grid; grid-template-columns:1fr 1fr; gap:2px 12px; margin:8px 0 0; padding:0; list-style:none; font-size:12.5px; color:var(--text2); } .rules li.ok { color:var(--ok); } .rules li::before { content:'○ '; } .rules li.ok::before { content:'● '; }
    .field { position:relative; } .eye { position:absolute; right:6px; top:25px; background:transparent; color:var(--text2); border:0; box-shadow:none; padding:6px 8px; font-size:12px; } .eye:hover:not(:disabled) { background:var(--surface2); color:var(--text); }
    .check { display:flex; gap:10px; align-items:flex-start; font-size:13.5px; font-weight:400; color:var(--text2); } .check input { width:18px; height:18px; margin-top:2px; flex:0 0 auto; }
    .go { padding:13px; font-size:15px; border-radius:10px; } .done { max-width:520px; margin:auto 0; } .done .tick { width:56px; height:56px; border-radius:50%; background:var(--ok-bg); color:var(--ok); display:grid; place-items:center; font-size:28px; margin-bottom:16px; }
    @media (max-width:900px) { .split { grid-template-columns:1fr; } .side { padding:24px; gap:14px; } .side ul, .side h2 { display:none; } .main { padding:20px 20px 40px; } .two { grid-template-columns:1fr; } .rules { grid-template-columns:1fr; } }
  `],
  template: `
  <div class="split">
    <aside class="side">
      <a class="logo" routerLink="/"><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="4" y="3" width="16" height="7" rx="1.5"/><path d="M7 10v4h10v-4"/><rect x="7" y="14" width="10" height="7" rx="1"/></svg>PrintFlow</a>
      <h2>Créez votre compte et lancez votre première commande.</h2>
      <ul>
        <li><i>1</i><span><b>Personnalisez en ligne</b>Choisissez un produit, ajoutez votre visuel, il est validé avant impression.</span></li>
        <li><i>2</i><span><b>Payez simplement</b>Carte, PayPal, à la livraison ou virement, avec reçu par e-mail.</span></li>
        <li><i>3</i><span><b>Suivez la fabrication</b>Chaque étape de votre commande est visible dans « Mes commandes ».</span></li>
      </ul>
    </aside>
    <div class="main">
      <div class="topbar"><span>Déjà un compte ? <a href="#" (click)="$event.preventDefault(); auth.login()">Se connecter</a></span><pf-theme-toggle /></div>
      @if (!sent()) {
      <form (ngSubmit)="submit()" novalidate autocomplete="on" aria-labelledby="ttl">
        <div><h1 class="t" id="ttl">Créer un compte</h1><p class="muted">Gratuit, en moins d'une minute.</p></div>
        @if (error()) { <div class="error" role="alert">{{ error() }}</div> }
        @if (auth.offline) { <div class="info">Le service d'authentification est momentanément injoignable. Réessayez dans un instant.</div> }
        <div class="seg" role="radiogroup" aria-label="Type de compte">
          <label [class.on]="type === 'INDIVIDUAL'"><input type="radio" name="type" value="INDIVIDUAL" [(ngModel)]="type"> Particulier</label>
          <label [class.on]="type === 'BUSINESS'"><input type="radio" name="type" value="BUSINESS" [(ngModel)]="type"> Entreprise</label>
        </div>
        <div class="two">
          <div><label for="fn">Prénom</label><input id="fn" name="fn" [(ngModel)]="firstName" autocomplete="given-name" required maxlength="60"></div>
          <div><label for="ln">Nom</label><input id="ln" name="ln" [(ngModel)]="lastName" autocomplete="family-name" required maxlength="60"></div>
        </div>
        @if (type === 'BUSINESS') {
          <div class="two">
            <div><label for="co">Nom de l'entreprise</label><input id="co" name="co" [(ngModel)]="company" autocomplete="organization" maxlength="100"></div>
            <div><label for="ice">ICE (15 chiffres, facultatif)</label><input id="ice" name="ice" [(ngModel)]="ice" inputmode="numeric" maxlength="15"></div>
          </div>
        }
        <div class="two">
          <div><label for="em">Adresse e-mail</label><input id="em" name="em" type="email" [(ngModel)]="email" autocomplete="email" required maxlength="120"></div>
          <div><label for="ph">Téléphone (facultatif)</label><input id="ph" name="ph" type="tel" [(ngModel)]="phone" autocomplete="tel" maxlength="20" placeholder="+212 6 00 00 00 00"></div>
        </div>
        <div class="field"><label for="pw">Mot de passe</label>
          <input id="pw" name="pw" [type]="show() ? 'text' : 'password'" [(ngModel)]="password" autocomplete="new-password" required maxlength="128" aria-describedby="rules">
          <button type="button" class="eye" (click)="show.set(!show())" [attr.aria-label]="show() ? 'Masquer le mot de passe' : 'Afficher le mot de passe'">{{ show() ? 'Masquer' : 'Afficher' }}</button>
          <div class="meter" [class.full]="score() === 5" aria-hidden="true">@for (i of [1,2,3,4,5]; track i) { <i [class.on]="score() >= i"></i> }</div>
          <ul class="rules" id="rules">@for (r of rules(); track r.t) { <li [class.ok]="r.ok">{{ r.t }}</li> }</ul>
        </div>
        <div><label for="pw2">Confirmer le mot de passe</label><input id="pw2" name="pw2" [type]="show() ? 'text' : 'password'" [(ngModel)]="password2" autocomplete="new-password" required maxlength="128">
          @if (password2 && password !== password2) { <div class="muted" style="color:var(--bad);margin-top:4px">Les mots de passe ne correspondent pas.</div> }</div>
        <div class="hp" aria-hidden="true"><label>Site web<input name="website" [(ngModel)]="website" tabindex="-1" autocomplete="off"></label></div>
        <label class="check"><input type="checkbox" name="terms" [(ngModel)]="terms"> <span>J'accepte les conditions d'utilisation et la politique de confidentialité de PrintFlow.</span></label>
        <button class="go" type="submit" [disabled]="busy()">{{ busy() ? 'Création…' : 'Créer mon compte' }}</button>
      </form>
      } @else {
        <div class="done" role="status">
          <div class="tick">✓</div>
          <h1 class="t">Vérifiez votre boîte mail</h1>
          <p class="muted">{{ message() }}</p>
          <p class="muted">Cliquez sur le lien reçu pour confirmer votre adresse, puis connectez-vous.</p>
          <p style="margin-top:20px"><button type="button" class="go" (click)="auth.login()">Me connecter</button></p>
        </div>
      }
    </div>
  </div>`,
})
export class SignupPage {
  auth = inject(AuthService); private http = inject(HttpClient);
  type = 'INDIVIDUAL'; firstName = ''; lastName = ''; company = ''; ice = ''; email = ''; phone = ''; password = ''; password2 = ''; website = ''; terms = false;
  show = signal(false); busy = signal(false); error = signal(''); sent = signal(false); message = signal('');
  rules() {
    const p = this.password, local = this.email.split('@')[0].toLowerCase();
    return [{ t: '12 caractères minimum', ok: p.length >= 12 }, { t: 'Une majuscule', ok: /\p{Lu}/u.test(p) }, { t: 'Une minuscule', ok: /\p{Ll}/u.test(p) },
      { t: 'Un chiffre', ok: /\d/.test(p) }, { t: 'Un caractère spécial', ok: /[^\p{L}\d]/u.test(p) }, { t: 'Sans votre e-mail', ok: p.length > 0 && !(local.length >= 3 && p.toLowerCase().includes(local)) }];
  }
  score() { return this.rules().slice(0, 5).filter(r => r.ok).length; }
  submit() {
    this.error.set('');
    const e = this.email.trim();
    if (!this.firstName.trim() || !this.lastName.trim()) return this.error.set('Renseignez votre prénom et votre nom.');
    if (!/^[^@\s]+@[^@\s]+\.[^@\s]{2,}$/.test(e)) return this.error.set('Adresse e-mail invalide.');
    if (this.type === 'BUSINESS' && this.company.trim().length < 2) return this.error.set("Renseignez le nom de l'entreprise.");
    if (this.type === 'BUSINESS' && this.ice && !/^\d{15}$/.test(this.ice)) return this.error.set("L'ICE comporte 15 chiffres.");
    if (this.rules().some(r => !r.ok)) return this.error.set('Le mot de passe ne respecte pas toutes les règles.');
    if (this.password !== this.password2) return this.error.set('Les mots de passe ne correspondent pas.');
    if (!this.terms) return this.error.set("Acceptez les conditions d'utilisation pour continuer.");
    this.busy.set(true);
    this.http.post<any>('/api/public/register', { firstName: this.firstName, lastName: this.lastName, email: e, phone: this.phone, accountType: this.type,
      companyName: this.company, ice: this.ice, password: this.password, acceptTerms: this.terms, website: this.website }).subscribe({
      next: r => { this.busy.set(false); this.password = this.password2 = ''; this.message.set(r?.message ?? 'Compte créé.'); this.sent.set(true); },
      error: err => { this.busy.set(false); this.error.set(err?.error?.detail ?? err?.error?.message ?? 'Inscription impossible pour le moment. Réessayez.'); },
    });
  }
}
