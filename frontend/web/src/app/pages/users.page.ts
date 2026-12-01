import { Component, inject, signal, OnInit } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorText } from '../api.service';

const ROLE_LABELS: Record<string, string> = {
  ROLE_ADMIN: 'Administrateur', ROLE_MANAGER: 'Direction', ROLE_SALES: 'Commercial', ROLE_PRODUCTION_MANAGER: 'Resp. production',
  ROLE_OPERATOR: 'Opérateur', ROLE_WAREHOUSE: 'Magasinier', ROLE_QUALITY: 'Qualité', ROLE_MAINTENANCE: 'Maintenance', ROLE_CUSTOMER: 'Client',
};

/** Admin screen: users of the Keycloak realm. Invitation, roles, activation and password reset mails are sent by Keycloak. */
@Component({
  standalone: true,
  imports: [FormsModule],
  template: `
    <h1>Utilisateurs</h1>
    <p class="muted">Comptes du royaume Keycloak PRINTFLOW. Un nouvel utilisateur reçoit un e-mail pour confirmer son adresse et choisir son mot de passe. Les mots de passe ne passent jamais par cette page.</p>
    @if (err()) { <div class="error" role="alert">{{ err() }}</div> }
    @if (msg()) { <div class="info" role="status">{{ msg() }}</div> }

    <div class="card">
      <h3>Inviter un utilisateur</h3>
      <div class="form">
        <div><label for="un">Nom d'utilisateur</label><input id="un" [(ngModel)]="f.username" maxlength="40" autocomplete="off"></div>
        <div><label for="em">E-mail</label><input id="em" type="email" [(ngModel)]="f.email" autocomplete="off"></div>
        <div><label for="fn">Prénom</label><input id="fn" [(ngModel)]="f.firstName" maxlength="60"></div>
        <div><label for="ln">Nom</label><input id="ln" [(ngModel)]="f.lastName" maxlength="60"></div>
        <div><label for="rl">Rôle</label>
          <select id="rl" [(ngModel)]="f.role">@for (r of roleKeys; track r) { <option [value]="r">{{ label(r) }}</option> }</select></div>
      </div>
      <div class="row" style="margin-top:14px"><button (click)="create()" [disabled]="busy()">Créer et envoyer l'invitation</button></div>
    </div>

    <div class="row" style="margin:18px 0 8px"><input aria-label="Rechercher" placeholder="Rechercher un nom ou un e-mail…" [(ngModel)]="q" (keyup.enter)="load()" style="max-width:320px"><button class="secondary" (click)="load()">Rechercher</button></div>
    @if (loading()) { <div class="skeleton"></div><div class="skeleton"></div> }
    @else if (users().length === 0) { <div class="card empty"><div>Aucun utilisateur trouvé.</div></div> }
    @else {
      <table><thead><tr><th>Utilisateur</th><th>E-mail</th><th>Rôle</th><th>État</th><th></th></tr></thead><tbody>
        @for (u of users(); track u.id) {
          <tr>
            <td>{{ u.username }}<div class="muted">{{ u.firstName }} {{ u.lastName }}</div></td>
            <td>{{ u.email }}</td>
            <td><select style="min-width:170px" [attr.aria-label]="'Rôle de ' + u.username" [ngModel]="u.roles[0]" (ngModelChange)="setRole(u, $event)">
              @for (r of roleKeys; track r) { <option [value]="r">{{ label(r) }}</option> }</select></td>
            <td>@if (u.enabled) { <span class="badge ok">actif</span> } @else { <span class="badge bad">désactivé</span> }
              @if (!u.emailVerified) { <span class="badge warn">e-mail non confirmé</span> }</td>
            <td><div class="row">
              <button class="secondary" (click)="reset(u)" [disabled]="busy()">Réinitialiser le mot de passe</button>
              @if (!u.emailVerified) { <button class="secondary" (click)="resend(u)" [disabled]="busy()">Renvoyer l'invitation</button> }
              <button class="secondary" (click)="toggle(u)" [disabled]="busy()">{{ u.enabled ? 'Désactiver' : 'Réactiver' }}</button></div></td>
          </tr>
        }
      </tbody></table>
    }
  `,
})
export class UsersPage implements OnInit {
  private api = inject(ApiService);
  roleKeys = Object.keys(ROLE_LABELS);
  users = signal<any[]>([]); loading = signal(true); busy = signal(false); err = signal(''); msg = signal('');
  q = ''; f: any = { username: '', email: '', firstName: '', lastName: '', role: 'ROLE_SALES' };
  label(r: string) { return ROLE_LABELS[r] ?? r; }
  ngOnInit() { this.load(); }
  load() {
    this.loading.set(true);
    this.api.get<any[]>('/api/admin/users', { search: this.q }).subscribe({
      next: u => { this.users.set(u); this.loading.set(false); },
      error: e => { this.err.set(errorText(e)); this.loading.set(false); },
    });
  }
  private run(obs: any, ok: (r: any) => string, reload = true) {
    this.busy.set(true); this.err.set(''); this.msg.set('');
    obs.subscribe({
      next: (r: any) => { this.msg.set(ok(r)); this.busy.set(false); if (reload) this.load(); },
      error: (e: any) => { this.err.set(errorText(e)); this.busy.set(false); this.load(); },
    });
  }
  create() {
    const f = this.f;
    this.run(this.api.post('/api/admin/users', { username: f.username.trim(), email: f.email.trim(), firstName: f.firstName.trim(), lastName: f.lastName.trim(), roles: [f.role] }),
      r => { this.f = { username: '', email: '', firstName: '', lastName: '', role: 'ROLE_SALES' };
        return r.activationEmailSent ? `Utilisateur créé. Invitation envoyée à ${r.email}.` : `Utilisateur créé, mais l'e-mail n'a pas pu partir (vérifiez le SMTP de Keycloak). Utilisez « Renvoyer l'invitation ».`; });
  }
  setRole(u: any, role: string) { this.run(this.api.put(`/api/admin/users/${u.id}/roles`, { roles: [role] }), () => `Rôle de ${u.username} : ${this.label(role)}.`); }
  toggle(u: any) { this.run(this.api.put(`/api/admin/users/${u.id}/enabled`, { enabled: !u.enabled }), () => `${u.username} : ${u.enabled ? 'compte désactivé' : 'compte réactivé'}.`); }
  reset(u: any) { this.run(this.api.post(`/api/admin/users/${u.id}/reset-password`), r => r.emailSent ? `E-mail de réinitialisation envoyé à ${u.email}.` : `L'e-mail n'a pas pu partir (SMTP).`, false); }
  resend(u: any) { this.run(this.api.post(`/api/admin/users/${u.id}/resend-activation`), r => r.emailSent ? `Invitation renvoyée à ${u.email}.` : `L'e-mail n'a pas pu partir (SMTP).`, false); }
}
