import { Component, inject, signal, OnInit } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorText } from '../api.service';

/** Admin screen: choose the model provider, model name and API key. The key is write-only. */
@Component({
  standalone: true,
  imports: [FormsModule],
  template: `
    <h1>Assistant IA</h1>
    <p class="muted">Choisissez le fournisseur, le nom du modèle et la clé API. La clé est chiffrée et ne peut plus être relue après l'enregistrement. Les modèles locaux (Ollama, LM Studio) n'ont pas besoin de clé.</p>
    @if (err()) { <div class="error" role="alert">{{ err() }}</div> }
    @if (msg()) { <div class="info" role="status">{{ msg() }}</div> }

    <div class="card">
      <h3>{{ editId() ? 'Modifier le fournisseur' : 'Ajouter un fournisseur' }}</h3>
      <div class="form">
        <div><label for="pre">Modèle prédéfini</label>
          <select id="pre" (change)="preset($any($event.target).value)"><option value="">Choisir…</option>@for (p of presets(); track p.id) { <option [value]="p.id">{{ p.label }}</option> }</select></div>
        <div><label for="nm">Nom affiché</label><input id="nm" [(ngModel)]="f.name" maxlength="80"></div>
        <div><label for="kd">Type d'API</label>
          <select id="kd" [(ngModel)]="f.kind"><option value="OPENAI_COMPATIBLE">Compatible OpenAI (OpenAI, Mistral, Groq, DeepSeek, Ollama…)</option><option value="ANTHROPIC">Anthropic (Claude)</option><option value="GEMINI">Google Gemini</option></select></div>
        <div><label for="bu">URL de base</label><input id="bu" [(ngModel)]="f.baseUrl" placeholder="https://api.openai.com/v1"></div>
        <div><label for="md">Nom du modèle</label><input id="md" [(ngModel)]="f.model" placeholder="gpt-4o-mini"></div>
        <div><label for="ak">Clé API {{ editId() ? '(laisser vide pour conserver)' : '' }}</label><input id="ak" type="password" autocomplete="new-password" [(ngModel)]="f.apiKey" placeholder="sk-…"></div>
        <div><label for="tp">Température (0 à 2)</label><input id="tp" type="number" step="0.1" min="0" max="2" [(ngModel)]="f.temperature"></div>
        <div><label for="mt">Réponse max (tokens)</label><input id="mt" type="number" min="16" max="8000" [(ngModel)]="f.maxTokens"></div>
      </div>
      <div class="row" style="margin-top:14px">
        <button (click)="save()" [disabled]="busy()">{{ editId() ? 'Enregistrer' : 'Ajouter' }}</button>
        @if (editId()) { <button class="secondary" (click)="reset()">Annuler</button> }
      </div>
    </div>

    <h2>Fournisseurs configurés</h2>
    @if (loading()) { <div class="skeleton"></div><div class="skeleton"></div> }
    @else if (list().length === 0) {
      <div class="card empty"><svg viewBox="0 0 64 64" aria-hidden="true"><rect x="10" y="14" width="44" height="30" rx="4"/><path d="M22 52h20M32 44v8M22 26h20M22 33h12"/></svg><div>Aucun fournisseur. Ajoutez un modèle pour activer l'assistant.</div></div>
    } @else {
      <table><thead><tr><th>Nom</th><th>Type</th><th>Modèle</th><th>Clé</th><th>État</th><th></th></tr></thead><tbody>
        @for (p of list(); track p.id) {
          <tr><td>{{ p.name }}</td><td>{{ p.kind }}</td><td>{{ p.model }}<div class="muted">{{ p.baseUrl }}</div></td>
            <td>{{ p.hasKey ? p.keyHint : 'aucune' }}</td>
            <td>@if (p.isDefault) { <span class="badge ok">par défaut</span> } @if (!p.enabled) { <span class="badge warn">désactivé</span> }
              @if (res()[p.id]; as r) { <div><span class="badge" [class.ok]="r.ok" [class.bad]="!r.ok">{{ r.ok ? 'Test OK' : 'Échec' }}</span> <span class="muted">{{ r.message }}</span></div> }</td>
            <td><div class="row">
              <button class="secondary" (click)="test(p.id)" [disabled]="busy()">Tester</button>
              <button class="secondary" (click)="edit(p)">Modifier</button>
              @if (!p.isDefault && p.enabled) { <button class="secondary" (click)="makeDefault(p.id)">Par défaut</button> }
              <button class="danger" (click)="remove(p)">Supprimer</button></div></td></tr>
        }
      </tbody></table>
    }
  `,
})
export class AssistantSettingsPage implements OnInit {
  private api = inject(ApiService);
  list = signal<any[]>([]); presets = signal<any[]>([]); loading = signal(true); busy = signal(false);
  err = signal(''); msg = signal(''); res = signal<Record<string, any>>({}); editId = signal<string | null>(null);
  f: any = this.blank();
  blank() { return { name: '', kind: 'OPENAI_COMPATIBLE', baseUrl: '', model: '', apiKey: '', temperature: 0.2, maxTokens: 700 }; }
  ngOnInit() {
    this.api.get('/api/assistant/presets').subscribe({ next: (p: any) => this.presets.set(p), error: (e) => this.err.set(errorText(e)) });
    this.reload();
  }
  reload() { this.api.get('/api/assistant/providers').subscribe({ next: (l: any) => { this.list.set(l); this.loading.set(false); }, error: (e) => { this.err.set(errorText(e)); this.loading.set(false); } }); }
  preset(id: string) { const p = this.presets().find(x => x.id === id); if (p) this.f = { ...this.f, name: this.f.name || p.label, kind: p.kind, baseUrl: p.baseUrl, model: p.model }; }
  edit(p: any) { this.editId.set(p.id); this.f = { name: p.name, kind: p.kind, baseUrl: p.baseUrl, model: p.model, apiKey: '', temperature: p.temperature, maxTokens: p.maxTokens, enabled: p.enabled }; window.scrollTo({ top: 0 }); }
  reset() { this.editId.set(null); this.f = this.blank(); }
  private done(m: string) { this.msg.set(m); this.err.set(''); this.busy.set(false); this.reset(); this.reload(); }
  private fail(e: any) { this.err.set(errorText(e)); this.msg.set(''); this.busy.set(false); }
  save() {
    this.busy.set(true); this.err.set(''); this.msg.set('');
    const body = { ...this.f, apiKey: this.f.apiKey || null };
    const id = this.editId();
    (id ? this.api.put(`/api/assistant/providers/${id}`, body) : this.api.post('/api/assistant/providers', body)).subscribe({ next: () => this.done('Fournisseur enregistré.'), error: (e) => this.fail(e) });
  }
  test(id: string) { this.busy.set(true); this.api.post(`/api/assistant/providers/${id}/test`).subscribe({ next: (r: any) => { this.res.update(x => ({ ...x, [id]: r })); this.busy.set(false); }, error: (e) => this.fail(e) }); }
  makeDefault(id: string) { this.api.post(`/api/assistant/providers/${id}/default`).subscribe({ next: () => this.done('Fournisseur par défaut mis à jour.'), error: (e) => this.fail(e) }); }
  remove(p: any) { if (!confirm(`Supprimer « ${p.name} » ?`)) return; this.api.delete(`/api/assistant/providers/${p.id}`).subscribe({ next: () => this.done('Fournisseur supprimé.'), error: (e) => this.fail(e) }); }
}
