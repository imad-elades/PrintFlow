import { Component, inject, OnDestroy, OnInit, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { DatePipe } from '@angular/common';
import { ApiService, errorText } from '../api.service';
import { AuthService } from '../auth.service';

@Component({
  selector: 'pf-messages', standalone: true, imports: [FormsModule, DatePipe],
  styles: [`
    .wrap { display:grid; grid-template-columns:260px 1fr; gap:16px; height:calc(100vh - 130px); }
    .side { overflow:auto; border:1px solid var(--line); border-radius:var(--radius); background:var(--surface); }
    .side .ch { padding:10px 12px; cursor:pointer; border-bottom:1px solid var(--line); display:flex; justify-content:space-between; }
    .side .ch.on { background:var(--accent-weak); color:var(--accent); } .side h4 { margin:10px 12px 4px; font-size:11px; text-transform:uppercase; opacity:.6; }
    .main { display:flex; flex-direction:column; border:1px solid var(--line); border-radius:var(--radius); background:var(--surface); min-width:0; }
    .msgs { flex:1; overflow:auto; padding:12px 16px; } .m { margin-bottom:10px; } .m small { opacity:.6; } .m.me { text-align:right; }
    .m .b { display:inline-block; padding:7px 11px; border-radius:10px; background:var(--surface2); max-width:80%; text-align:left; white-space:pre-wrap; } .m.me .b { background:var(--accent-weak); }
    .send { display:flex; gap:8px; padding:10px; border-top:1px solid var(--line); }
  `],
  template: `
    <h1>Messagerie interne</h1>
    @if (error()) { <div class="error">{{ error() }}</div> }
    <div class="wrap">
      <div class="side">
        <h4>Canaux et groupes</h4>
        @for (c of groups(); track c.id) { <div class="ch" [class.on]="cur()?.id === c.id" (click)="select(c)"><span># {{ c.name }}</span>@if (+c.unread > 0) { <span class="badge">{{ c.unread }}</span> }</div> }
        <h4>Messages directs</h4>
        @for (c of directs(); track c.id) { <div class="ch" [class.on]="cur()?.id === c.id" (click)="select(c)"><span>{{ c.name }}</span>@if (+c.unread > 0) { <span class="badge">{{ c.unread }}</span> }</div> }
        <div style="padding:10px">
          <select [(ngModel)]="dmUser" (change)="openDirect()"><option value="">+ Nouveau message direct…</option>@for (u of people(); track u.username) { <option [value]="u.username">{{ u.displayName || u.username }} ({{ u.roles }})</option> }</select>
          <button class="secondary" style="margin-top:8px;width:100%" (click)="newGroup.set(!newGroup())">+ Nouveau groupe</button>
          @if (newGroup()) {
            <input style="margin-top:8px" placeholder="Nom du groupe" [(ngModel)]="gName">
            <select multiple style="margin-top:6px;height:110px" [(ngModel)]="gMembers">@for (u of people(); track u.username) { <option [value]="u.username">{{ u.displayName || u.username }}</option> }</select>
            <button style="margin-top:6px;width:100%" (click)="createGroup()">Créer</button>
          }
        </div>
      </div>
      <div class="main">
        @if (cur(); as c) {
          <div class="row" style="padding:10px 16px;border-bottom:1px solid var(--line);justify-content:space-between"><b>{{ c.kind === 'DIRECT' ? c.name : '# ' + c.name }}</b><span style="opacity:.6">{{ members().length }} membre(s)</span></div>
          <div class="msgs" id="msgs">
            @for (m of msgs(); track m.id) { <div class="m" [class.me]="m.author === auth.username"><small>{{ m.author }} · {{ m.createdAt | date:'dd/MM HH:mm' }}</small><br><span class="b">{{ m.deleted ? '(message supprimé)' : m.body }}</span></div> }
            @if (!msgs().length) { <p class="muted">Aucun message. Écrivez le premier.</p> }
          </div>
          <div class="send"><input style="flex:1" placeholder="Votre message…" [(ngModel)]="text" (keydown.enter)="send()"><button (click)="send()">Envoyer</button></div>
        } @else { <p class="muted" style="padding:20px">Choisissez un canal ou un message direct.</p> }
      </div>
    </div>`,
})
export class MessagesPage implements OnInit, OnDestroy {
  private api = inject(ApiService); private route = inject(ActivatedRoute); auth = inject(AuthService);
  chans = signal<any[]>([]); cur = signal<any>(null); msgs = signal<any[]>([]); members = signal<any[]>([]); people = signal<any[]>([]);
  error = signal(''); text = ''; dmUser = ''; newGroup = signal(false); gName = ''; gMembers: string[] = []; private t: any;
  groups() { return this.chans().filter(c => c.kind !== 'DIRECT'); } directs() { return this.chans().filter(c => c.kind === 'DIRECT'); }
  ngOnInit() {
    this.loadChans(true); this.api.get('/api/comm/directory').subscribe({ next: (p: any) => this.people.set(p.filter((u: any) => u.username !== this.auth.username)), error: () => {} });
    this.t = setInterval(() => { if (!document.hidden) { this.loadChans(false); this.refresh(); } }, 5000);
  }
  ngOnDestroy() { clearInterval(this.t); }
  loadChans(first: boolean) {
    this.api.get('/api/comm/channels').subscribe({ next: (l: any) => { this.chans.set(l); if (first) { const want = this.route.snapshot.queryParamMap.get('c'); const c = l.find((x: any) => x.id === want) ?? l.find((x: any) => x.kind === 'PUBLIC'); if (c) this.select(c); } }, error: e => this.error.set(errorText(e)) });
  }
  select(c: any) { this.cur.set(c); this.msgs.set([]); this.refresh(); this.api.get(`/api/comm/channels/${c.id}/members`).subscribe({ next: (m: any) => this.members.set(m), error: () => {} }); }
  refresh() { const c = this.cur(); if (!c) return; this.api.get(`/api/comm/channels/${c.id}/messages`).subscribe({ next: (m: any) => { if (this.cur()?.id === c.id) { const grew = m.length !== this.msgs().length; this.msgs.set(m); if (grew) setTimeout(() => { const el = document.getElementById('msgs'); if (el) el.scrollTop = el.scrollHeight; }); } }, error: e => this.error.set(errorText(e)) }); }
  send() { const c = this.cur(); const b = this.text.trim(); if (!c || !b) return; this.text = ''; this.api.post(`/api/comm/channels/${c.id}/messages`, { body: b }).subscribe({ next: () => this.refresh(), error: e => this.error.set(errorText(e)) }); }
  openDirect() { if (!this.dmUser) return; const u = this.dmUser; this.dmUser = ''; this.api.post('/api/comm/channels/direct', { username: u }).subscribe({ next: (c: any) => { this.loadChans(false); this.select({ ...c, name: u }); }, error: e => this.error.set(errorText(e)) }); }
  createGroup() { if (!this.gName.trim()) return; this.api.post('/api/comm/channels', { name: this.gName, members: this.gMembers }).subscribe({ next: (c: any) => { this.newGroup.set(false); this.gName = ''; this.gMembers = []; this.loadChans(false); this.select(c); }, error: e => this.error.set(errorText(e)) }); }
}
