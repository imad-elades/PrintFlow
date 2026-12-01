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
    .fab { position:fixed; right:20px; bottom:22px; z-index:10; width:60px; height:60px; border-radius:50%; padding:0; background:var(--ink); border:0; box-shadow:0 6px 18px #1f1b1640; display:grid; place-items:center; transition:transform .2s cubic-bezier(.3,1.5,.5,1); } .fab:hover:not(:disabled) { transform:scale(1.1) rotate(-6deg); background:var(--ink); } .fab svg { width:38px; height:38px; } .fab .eye { animation:blink 4s infinite; transform-origin:center; transform-box:fill-box; } @keyframes blink { 0%,94%,100% { transform:scaleY(1) } 97% { transform:scaleY(.1) } }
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
    @if (!open()) { <button class="fab" (click)="toggle()" aria-label="Ouvrir l'assistant IA" title="Demandez-moi quelque chose"><svg viewBox="0 0 40 40" aria-hidden="true"><path d="M8 28 Q8 10 20 10 Q32 10 32 28 L32 31 L26 28 Z" fill="#fffdf9"/><path d="M8 17 Q8 8 20 8 Q32 8 32 17 L32 26 Q32 29 28 29 L14 29 L8 33Z" fill="#fffdf9"/><rect x="11" y="15" width="18" height="9" rx="4.5" fill="#1f1b16"/><ellipse class="eye" cx="16" cy="19.5" rx="1.9" ry="2.4" fill="#ffb199"/><ellipse class="eye" cx="24" cy="19.5" rx="1.9" ry="2.4" fill="#ffb199"/><path d="M18 22.6 Q20 24 22 22.6" stroke="#ffb199" stroke-width="1.2" fill="none" stroke-linecap="round"/><circle cx="20" cy="5" r="2" fill="#d9480f"/><path d="M20 7 L20 9" stroke="#fffdf9" stroke-width="1.5"/></svg></button> }
    @else {
      <section class="panel" role="dialog" aria-label="Assistant IA">
        <header><div><b>Assistant PrintFlow</b><small>{{ statusText() }}</small></div><button class="x" (click)="toggle()" aria-label="Fermer l'assistant">×</button></header>
        <div class="log" #log aria-live="polite">
          @if (!configured()) {
            <div class="info">Aide intégrée : je réponds sur votre rôle, vos écrans, les règles et les chiffres en direct. Pas de modèle IA branché pour les questions libres.
              @if (auth.hasAny('ADMIN')) { <a href="/assistant-settings" (click)="goSettings($event)">Ajouter un modèle</a> }</div>
          }
          @if (msgs().length === 0) {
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
          <input [(ngModel)]="text" name="t" maxlength="2000" placeholder="Votre question…" aria-label="Votre question" [disabled]="busy()" autocomplete="off">
          <button [disabled]="busy() || !text.trim()">Envoyer</button>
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
  get hints(): string[] {
    const a = this.auth, base = ['Que puis-je faire ?'];
    if (a.hasAny('ADMIN')) return [...base, 'Combien de commandes ?', 'Quelles machines sont en panne ?', 'Quels stocks sont bas ?'];
    if (a.hasAny('MANAGER')) return [...base, 'Quelles commandes sont en retard ?', 'Quelle est la qualité ?', 'Combien de commandes ?'];
    if (a.hasAny('SALES')) return [...base, 'Comment créer une commande ?', 'Combien de commandes ?', 'Comment encaisser un paiement ?'];
    if (a.hasAny('PRODUCTION_MANAGER')) return [...base, 'Quels ordres sont en retard ?', 'Quels stocks sont bas ?', 'Que dit la règle RG02 ?'];
    if (a.hasAny('OPERATOR')) return [...base, 'Que dit la règle RG06 ?', 'Que dit la règle RG07 ?'];
    if (a.hasAny('WAREHOUSE')) return [...base, 'Quels stocks sont bas ?', 'Que dit la règle RG04 ?'];
    if (a.hasAny('QUALITY')) return [...base, 'Quelle est la qualité ?', 'Que dit la règle RG08 ?'];
    if (a.hasAny('MAINTENANCE')) return [...base, 'Quelles machines sont en panne ?'];
    return [...base, 'Comment payer ma commande ?', 'Quelles méthodes de paiement ?'];
  }

  toggle() {
    this.open.set(!this.open());
    if (this.open()) this.api.get('/api/assistant/status').subscribe({
      next: (s: any) => { this.configured.set(!!s.configured); this.statusText.set(s.configured ? `${s.provider} · ${s.model}` : 'Aide intégrée'); },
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
