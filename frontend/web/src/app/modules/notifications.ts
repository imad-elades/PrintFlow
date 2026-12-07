import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { DatePipe } from '@angular/common';
import { ApiService, errorText } from '../api.service';

export interface Notif { id: string; type: string; severity: string; title: string; body?: string; link?: string; createdAt: number; read: boolean }

/** Bell in the sidebar: unread counter (polled every 15 s) + a short dropdown. */
@Component({
  selector: 'pf-bell', standalone: true, imports: [DatePipe, RouterLink],
  styles: [`
    .bell { position:relative; } .bell > button { position:relative; }
    .cnt { position:absolute; top:-6px; right:-6px; background:var(--bad,#b3261e); color:#fff; border-radius:10px; font:600 10px sans-serif; padding:1px 6px; }
    .dd { position:fixed; left:12px; bottom:70px; width:340px; max-height:60vh; overflow:auto; z-index:30; background:var(--surface); border:1px solid var(--line2); border-radius:var(--radius); }
    .dd .it { padding:10px 12px; border-bottom:1px solid var(--line); cursor:pointer; } .dd .it.unread { background:var(--accent-weak); }
    .dd .it small { opacity:.65; display:block; } .hd { display:flex; justify-content:space-between; padding:8px 12px; align-items:center; }
  `],
  template: `
    <div class="bell">
      <button class="secondary" (click)="toggle()" aria-label="Notifications" id="pf-bell">🔔 @if (unread() > 0) { <span class="cnt" id="pf-bell-count">{{ unread() }}</span> }</button>
      @if (open()) {
        <div class="dd" role="dialog" aria-label="Notifications">
          <div class="hd"><b>Notifications</b><span><button class="secondary" (click)="readAll()">Tout lire</button> <a [routerLink]="'/notifications'" (click)="open.set(false)">Voir tout</a></span></div>
          @for (n of items(); track n.id) {
            <div class="it" [class.unread]="!n.read" (click)="go(n)"><b>{{ n.title }}</b>@if (n.body) { <small>{{ n.body }}</small> }<small>{{ n.createdAt | date:'dd/MM HH:mm' }}</small></div>
          } @empty { <div class="it">Aucune notification</div> }
        </div>
      }
    </div>`,
})
export class NotificationBell implements OnInit, OnDestroy {
  private api = inject(ApiService); private router = inject(Router);
  unread = signal(0); open = signal(false); items = signal<Notif[]>([]); private t: any;
  ngOnInit() { this.poll(); this.t = setInterval(() => { if (!document.hidden) this.poll(); }, 15000); }
  ngOnDestroy() { clearInterval(this.t); }
  poll() { this.api.get('/api/notifications/unread-count').subscribe({ next: (r: any) => this.unread.set(r.unread ?? 0), error: () => {} }); }
  toggle() { this.open.set(!this.open()); if (this.open()) this.api.get('/api/notifications', { limit: 15 }).subscribe({ next: (r: any) => { this.items.set(r.items ?? []); this.unread.set(r.unread ?? 0); }, error: () => {} }); }
  go(n: Notif) { this.api.post(`/api/notifications/${n.id}/read`).subscribe({ next: () => this.poll(), error: () => {} }); this.open.set(false); if (n.link) this.router.navigateByUrl(n.link); }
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
