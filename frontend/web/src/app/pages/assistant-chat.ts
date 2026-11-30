import { Component, inject, signal, ElementRef, ViewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { ApiService, errorText } from '../api.service';
import { AuthService } from '../auth.service';

interface Msg { role: 'user' | 'assistant'; content: string; sources?: string[]; error?: boolean }

/** Floating assistant for every role. Answers use live data limited to what the user's role can read. */
@Component({
  selector: 'pf-assistant-chat',
  standalone: true,
  imports: [FormsModule],
  styles: [`
    .fab { position:fixed; right:18px; bottom:56px; z-index:10; border-radius:20px; padding:8px 16px; }
    .panel { position:fixed; right:18px; bottom:56px; z-index:15; width:min(400px,calc(100vw - 24px)); height:min(560px,calc(100vh - 90px)); background:var(--surface); border:1px solid var(--line2); border-radius:10px; display:flex; flex-direction:column; box-shadow:0 8px 28px rgba(20,30,50,.16); }
    header { display:flex; justify-content:space-between; align-items:center; padding:10px 14px; border-bottom:1px solid var(--line); }
    header b { font-size:14px; } header small { display:block; color:var(--text2); font-size:12px; }
    .log { flex:1; overflow:auto; padding:12px 14px; display:flex; flex-direction:column; gap:10px; }
    .m { max-width:88%; padding:8px 12px; border-radius:10px; white-space:pre-wrap; word-break:break-word; }
    .m.user { align-self:flex-end; background:var(--accent); color:#fff; }
    .m.assistant { align-self:flex-start; background:var(--surface2); }
    .m.error { background:var(--bad-bg); color:#7a151b; }
    .src { font-size:11px; color:var(--text2); margin-top:4px; }
    form { display:flex; gap:8px; padding:10px 12px; border-top:1px solid var(--line); }
    .hints { display:flex; flex-wrap:wrap; gap:6px; } .hints button { font-weight:500; }
    .x { background:transparent; color:var(--text2); border:0; padding:2px 8px; font-size:18px; line-height:1; } .x:hover:not(:disabled) { background:var(--surface2); }
  `],
  template: `
    @if (!open()) { <button class="fab" (click)="toggle()" aria-label="Ouvrir l'assistant IA">Assistant IA</button> }
    @else {
      <section class="panel" role="dialog" aria-label="Assistant IA">
        <header><div><b>Assistant PrintFlow</b><small>{{ statusText() }}</small></div><button class="x" (click)="toggle()" aria-label="Fermer l'assistant">×</button></header>
        <div class="log" #log aria-live="polite">
          @if (!configured()) {
            <div class="info">L'assistant n'est pas encore configuré.
              @if (auth.hasAny('ADMIN')) { <a href="/assistant-settings" (click)="goSettings($event)">Ajouter un modèle</a> } @else { Demandez à un administrateur d'ajouter un modèle. }</div>
          }
          @if (msgs().length === 0 && configured()) {
            <p class="muted">Posez une question sur vos commandes, stocks, machines, la qualité ou l'utilisation de l'application. Les réponses utilisent uniquement les données que votre rôle peut voir.</p>
            <div class="hints">@for (h of hints; track h) { <button class="secondary" (click)="ask(h)">{{ h }}</button> }</div>
          }
          @for (m of msgs(); track $index) {
            <div class="m" [class.user]="m.role==='user'" [class.assistant]="m.role==='assistant'" [class.error]="m.error">{{ m.content }}
              @if (m.sources?.length) { <div class="src">Sources : {{ m.sources!.join(', ') }}</div> }</div>
          }
          @if (busy()) { <div class="m assistant" role="status">Réflexion en cours…</div> }
        </div>
        <form (submit)="send($event)">
          <input [(ngModel)]="text" name="t" maxlength="2000" placeholder="Votre question…" aria-label="Votre question" [disabled]="!configured() || busy()" autocomplete="off">
          <button [disabled]="!configured() || busy() || !text.trim()">Envoyer</button>
        </form>
      </section>
    }
  `,
})
export class AssistantChat {
  auth = inject(AuthService); private api = inject(ApiService); private router = inject(Router);
  @ViewChild('log') logEl?: ElementRef<HTMLElement>;
  open = signal(false); busy = signal(false); configured = signal(true); statusText = signal('');
  msgs = signal<Msg[]>([]); text = '';
  hints = ['Quelles commandes sont en retard ?', 'Quels stocks sont bas ?', 'Comment créer une commande ?', 'Que dit la règle RG02 ?'];

  toggle() {
    this.open.set(!this.open());
    if (this.open()) this.api.get('/api/assistant/status').subscribe({
      next: (s: any) => { this.configured.set(!!s.configured); this.statusText.set(s.configured ? `${s.provider} · ${s.model}` : 'Non configuré'); },
      error: () => { this.configured.set(false); this.statusText.set('Service indisponible'); },
    });
  }
  goSettings(e: Event) { e.preventDefault(); this.open.set(false); this.router.navigateByUrl('/assistant-settings'); }
  ask(q: string) { this.text = q; this.send(); }
  send(e?: Event) {
    e?.preventDefault();
    const q = this.text.trim(); if (!q || this.busy()) return;
    const history = this.msgs().filter(m => !m.error).slice(-8).map(m => ({ role: m.role, content: m.content }));
    this.msgs.update(l => [...l, { role: 'user', content: q }]); this.text = ''; this.busy.set(true); this.scroll();
    this.api.post('/api/assistant/chat', { message: q, history, screen: this.router.url.split('?')[0] }).subscribe({
      next: (r: any) => { this.msgs.update(l => [...l, { role: 'assistant', content: r.answer, sources: r.sources }]); this.busy.set(false); this.scroll(); },
      error: (e) => { this.msgs.update(l => [...l, { role: 'assistant', content: errorText(e), error: true }]); this.busy.set(false); this.scroll(); },
    });
  }
  private scroll() { setTimeout(() => { const el = this.logEl?.nativeElement; if (el) el.scrollTop = el.scrollHeight; }); }
}
