import { Component, inject } from '@angular/core';
import { AuthService } from '../auth.service';

/** Shown when the signed-in user has no role allowed on the requested page (avoids a redirect loop on '/'). */
@Component({
  selector: 'pf-no-access', standalone: true,
  template: `
    <h1>Accès refusé</h1>
    <div class="card">
      <p>Votre compte <strong>{{ auth.username }}</strong> n'a aucun rôle autorisé pour cette page.</p>
      <p class="muted">Rôles reçus : {{ auth.roles.length ? auth.roles.join(', ') : 'aucun' }}. Demandez à un administrateur de vous attribuer un rôle.</p>
    </div>`,
})
export class NoAccessPage { auth = inject(AuthService); }
