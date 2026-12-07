import { Component, inject, signal, HostListener, ElementRef, ViewChild } from '@angular/core';
import { Router } from '@angular/router';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from './auth.service';
import { NAV } from './routes';
import { AssistantChat } from './pages/assistant-chat';
import { NotificationBell } from './modules/notifications';
import { ThemeToggleComponent } from './public/theme-toggle.component';

@Component({
  selector: 'pf-root',
  standalone: true,
  imports: [RouterOutlet, RouterLink, RouterLinkActive, AssistantChat, ThemeToggleComponent, NotificationBell],
  styles: [`
    .kbtn { position:fixed; right:18px; bottom:16px; font:12px 'IBM Plex Sans',sans-serif; padding:6px 10px; z-index:5; }
    .veil { position:fixed; inset:0; background:#1c243066; z-index:20; }
    .pal { position:fixed; z-index:21; top:14vh; left:50%; transform:translateX(-50%); width:min(560px,92vw); background:var(--surface); border:1px solid var(--line2); box-shadow:none; }
    .pal input { width:100%; border:0; border-bottom:1px solid var(--line); padding:16px; font:500 18px 'IBM Plex Sans',sans-serif; background:transparent; outline:0; box-sizing:border-box; }
    .pal ul { list-style:none; margin:0; padding:6px; max-height:46vh; overflow:auto; }
    .pal li { display:flex; justify-content:space-between; padding:10px 12px; cursor:pointer; font-weight:500; border-radius:var(--radius); }
    .pal li.on { background:var(--accent-weak); color:var(--accent); } .pal code { opacity:.6; font-size:12px; } .pal li.none { cursor:default; opacity:.6; }
  `],
  template: `
    @if (!auth.loggedIn) { <router-outlet /> } @else {
    <div class="shell">
      <aside class="rail">
        <div class="brand"><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="4" y="3" width="16" height="7" rx="1.5"/><path d="M7 10v4h10v-4"/><rect x="7" y="14" width="10" height="7" rx="1"/></svg>PrintFlow</div>
        <nav aria-label="Navigation principale">
          @for (n of visible(); track n.path) {
            <a [routerLink]="n.path" routerLinkActive="active" [routerLinkActiveOptions]="{ exact: n.path === '/' }">{{ n.label }}</a>
          }
        </nav>
        <div class="who">
                    <a routerLink="/profile" title="Mon profil">{{ auth.username }}</a>
          <pf-bell />
          <pf-theme-toggle />
          <button class="secondary" (click)="auth.logout()">Déconnexion</button>
        </div>
      </aside>
      <main class="rise"><router-outlet /></main>
      <pf-assistant-chat />
      <button class="kbtn secondary" (click)="open()" aria-label="Ouvrir la palette de commandes">Ctrl K</button>
      @if (palette()) {
        <div class="veil" (click)="close()"></div>
        <div class="pal" role="dialog" aria-label="Palette de commandes">
          <input #q placeholder="Aller à… (Clients, Commandes, Nouvelle commande)" [value]="query()" (input)="query.set($any($event.target).value); idx.set(0)" (keydown)="key($event)">
          <ul>
            @for (c of results(); track c.path; let i = $index) {
              <li [class.on]="i === idx()" (mouseenter)="idx.set(i)" (click)="go(c.path)"><span>{{ c.label }}</span><code>{{ c.path }}</code></li>
            } @empty { <li class="none">Aucun résultat</li> }
          </ul>
        </div>
      }
    </div>
    }
  `,
})
export class AppComponent {
  auth = inject(AuthService);
  private router = inject(Router);
  palette = signal(false); query = signal(''); idx = signal(0);
  @ViewChild('q') qEl?: ElementRef<HTMLInputElement>;
  items() { return [...this.visible().map(n => ({ label: n.label, path: n.path })),
    ...(this.auth.hasAny('ADMIN', 'SALES') ? [{ label: 'Nouvelle commande', path: '/orders/new' }] : [])]; }
  results() { const q = this.query().trim().toLowerCase(); return this.items().filter(i => !q || i.label.toLowerCase().includes(q)); }
  @HostListener('window:keydown', ['$event']) onKey(e: KeyboardEvent) {
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') { e.preventDefault(); this.palette() ? this.close() : this.open(); }
    else if (e.key === 'Escape' && this.palette()) this.close();
  }
  open() { this.query.set(''); this.idx.set(0); this.palette.set(true); setTimeout(() => this.qEl?.nativeElement.focus()); }
  close() { this.palette.set(false); }
  key(e: KeyboardEvent) {
    const n = this.results().length;
    if (e.key === 'ArrowDown') { e.preventDefault(); this.idx.set((this.idx() + 1) % Math.max(n, 1)); }
    else if (e.key === 'ArrowUp') { e.preventDefault(); this.idx.set((this.idx() - 1 + n) % Math.max(n, 1)); }
    else if (e.key === 'Enter') { const r = this.results()[this.idx()]; if (r) this.go(r.path); }
  }
  go(p: string) { this.close(); this.router.navigateByUrl(p); }
  visible() { return NAV.filter(n => this.auth.hasAny(...n.roles)); }
}
