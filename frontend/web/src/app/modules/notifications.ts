import { Component, ElementRef, HostListener, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { NavigationStart, Router, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { DatePipe } from '@angular/common';
import { ApiService, errorText } from '../api.service';

export interface Notif { id: string; type: string; severity: string; title: string; body?: string; link?: string; createdAt: number; read: boolean }

/** Bell in the sidebar: unread counter (polled every 15 s) + a short dropdown. */
@Component({
  selector: 'pf-bell', standalone: true, imports: [DatePipe, RouterLink],
  styles: [`
    .bell { position:relative; } .bell > button { position:relative; display:inline-grid; place-items:center; width:36px; height:32px; padding:0; }
    .bell svg { width:18px; height:18px; fill:none; stroke:currentColor; stroke-width:1.8; stroke-linecap:round; stroke-linejoin:round; }
    .cnt { position:absolute; top:-6px; right:-6px; min-width:16px; box-sizing:border-box; text-align:center; background:var(--bad,#b3261e); color:#fff; border-radius:10px; font:600 10px sans-serif; padding:2px 5px; line-height:12px; }
    @keyframes ddin { from { opacity:0; transform:translateY(8px) scale(.98); } to { opacity:1; transform:none; } }
    /* inside the dark rail the dropdown inherited pale text and white-on-white buttons: force readable colours */
    .dd { color:var(--text); font-size:13px; } .dd b { color:var(--text); } .dd small { color:var(--text2); opacity:1; }
    .dd button.secondary { background:var(--surface) !important; color:var(--text) !important; border:1px solid var(--line2) !important; padding:4px 9px; font-size:12px; }
    .dd button.secondary:disabled { opacity:.45; } .dd a { color:var(--accent); }
    .dd { animation:ddin .16s ease-out; transform-origin:bottom left; }
    @media (prefers-reduced-motion: reduce) { .dd { animation:none; } }
    .dd { position:fixed; left:12px; bottom:70px; width:340px; max-height:60vh; overflow:auto; z-index:30; background:var(--surface); border:1px solid var(--line2); border-radius:var(--radius); }
    .dd .it { padding:10px 12px; border-bottom:1px solid var(--line); cursor:pointer; } .dd .it.unread { background:var(--accent-weak); }
    .dd .it small { opacity:.65; display:block; } .hd { display:flex; justify-content:space-between; padding:8px 12px; align-items:center; }
  `],
  template: `
    <div class="bell">
      <button class="secondary" (click)="toggle()" [attr.aria-label]="unread() > 0 ? 'Notifications, ' + unread() + ' non lues' : 'Notifications'" [attr.aria-expanded]="open()" id="pf-bell"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 9a6 6 0 0 1 12 0c0 6 2 7.5 2 7.5H4S6 15 6 9Z"/><path d="M10 20a2 2 0 0 0 4 0"/></svg>@if (unread() > 0) { <span class="cnt" id="pf-bell-count">{{ unread() > 99 ? '99+' : unread() }}</span> }</button>
      @if (open()) {
        <div class="dd" role="dialog" aria-label="Notifications">
          <div class="hd"><b>Notifications</b><span><button class="secondary" (click)="readAll()" [disabled]="unread() === 0">Tout lire</button> <a [routerLink]="'/notifications'" (click)="open.set(false)">Voir tout</a> <button class="secondary" (click)="open.set(false)" aria-label="Fermer">×</button></span></div>
          @for (n of items(); track n.id) {
            <div class="it" [class.unread]="!n.read" (click)="go(n)"><b>{{ n.title }}</b>@if (n.body) { <small>{{ n.body }}</small> }<small>{{ n.createdAt | date:'dd/MM HH:mm' }}</small></div>
          } @empty { <div class="it">Aucune notification</div> }
        </div>
      }
    </div>`,
})
export class NotificationBell implements OnInit, OnDestroy {
  private api = inject(ApiService); private router = inject(Router); private host = inject(ElementRef);
  unread = signal(0); open = signal(false); items = signal<Notif[]>([]); private t: any; private nav?: Subscription;
  ngOnInit() { this.poll(); this.t = setInterval(() => { if (!document.hidden) this.poll(); }, 15000); this.nav = this.router.events.subscribe(e => { if (e instanceof NavigationStart) this.open.set(false); }); }
  ngOnDestroy() { clearInterval(this.t); this.nav?.unsubscribe(); }
  /** The dropdown closes on a click anywhere else and on Escape (it used to stay open). */
  @HostListener('document:click', ['$event']) onDoc(e: Event) { if (this.open() && !this.host.nativeElement.contains(e.target)) this.open.set(false); }
  @HostListener('document:keydown.escape') onEsc() { this.open.set(false); }
  poll() { this.api.get('/api/notifications/unread-count').subscribe({ next: (r: any) => this.unread.set(r.unread ?? 0), error: () => {} }); }
  toggle() { this.open.set(!this.open()); if (this.open()) this.api.get('/api/notifications', { limit: 15 }).subscribe({ next: (r: any) => { this.items.set(r.items ?? []); this.unread.set(r.unread ?? 0); }, error: () => {} }); }
  go(n: Notif) { if (!n.read) { this.items.update(l => l.map(x => x.id === n.id ? { ...x, read: true } : x)); this.unread.update(u => Math.max(0, u - 1)); } this.api.post(`/api/notifications/${n.id}/read`).subscribe({ next: () => this.poll(), error: () => this.poll() }); this.open.set(false); if (n.link) this.router.navigateByUrl(n.link); }
  readAll() { this.api.post('/api/notifications/read-all').subscribe({ next: () => { this.items.update(l => l.map(x => ({ ...x, read: true }))); this.unread.set(0); }, error: () => {} }); }
}

@Component({
  selector: 'pf-notifications-page', standalone: true, imports: [DatePipe],
  template: `
    <div class="row" style="justify-content:space-between"><h1>Notifications</h1>
      <div class="row"><label><input type="checkbox" [checked]="onlyUnread()" (change)="onlyUnread.set(!onlyUnread()); load()"> Non lues seulement</label><button class="secondary" (click)="readAll()">Tout marquer comme lu</button></div></div>
    @if (error()) { <div class="error">{{ error() }}</div> }
    <table><thead><tr><th></th><th>Date</th><th>Type</th><th>Titre</th><th>Détail</th><th>Préférence</th></tr></thead><tbody>
      @for (n of items(); track n.id) {
        <tr [style.font-weight]="n.read ? 400 : 600" style="cursor:pointer" (click)="open(n)">
          <td>{{ n.severity === 'CRITICAL' ? '🔴' : n.severity === 'WARNING' ? '🟠' : '🔵' }}</td><td>{{ n.createdAt | date:'dd/MM/yyyy HH:mm' }}</td><td><span class="badge">{{ n.type }}</span></td><td>{{ n.title }}</td><td>{{ n.body }}</td>
          <td (click)="$event.stopPropagation()"><button class="secondary" (click)="mute(n.type)">{{ prefs()[n.type] ? 'Réactiver' : 'Couper ce type' }}</button></td></tr>
      } @empty { <tr><td colspan="6">Aucune notification.</td></tr> }</tbody></table>`,
})
export class NotificationsPage implements OnInit {
  private api = inject(ApiService); private router = inject(Router);
  items = signal<Notif[]>([]); prefs = signal<Record<string, boolean>>({}); onlyUnread = signal(false); error = signal('');
  ngOnInit() { this.load(); this.api.get('/api/notifications/preferences').subscribe({ next: (p: any) => this.prefs.set(p), error: () => {} }); }
  load() { this.api.get('/api/notifications', { limit: 100, unread: this.onlyUnread() ? 'true' : '' }).subscribe({ next: (r: any) => this.items.set(r.items ?? []), error: e => this.error.set(errorText(e)) }); }
  open(n: Notif) { this.api.post(`/api/notifications/${n.id}/read`).subscribe({ next: () => { this.load(); if (n.link) this.router.navigateByUrl(n.link); }, error: e => this.error.set(errorText(e)) }); }
  readAll() { this.api.post('/api/notifications/read-all').subscribe({ next: () => this.load(), error: e => this.error.set(errorText(e)) }); }
  mute(type: string) { const m = !this.prefs()[type]; this.api.put(`/api/notifications/preferences/${type}`, { muted: m }).subscribe({ next: (p: any) => { this.prefs.set(p); this.load(); }, error: e => this.error.set(errorText(e)) }); }
}
