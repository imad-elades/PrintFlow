import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService, errorText } from '../../api.service';

const COLORS = ['#2457c5', '#1d7a4a', '#b4232c', '#8a5a00', '#6b4fa3', '#0e7c86', '#a8326b', '#5b6675'];

/** Nidation (nesting) of designs on a DTF film roll: the backend packs the designs in rows, this draws the film to scale. */
@Component({
  selector: 'pf-nesting', standalone: true, imports: [FormsModule],
  styles: [`.row { display:grid; grid-template-columns: 1.6fr .8fr .8fr .8fr auto; gap:8px; align-items:end; margin-bottom:6px; } .row label { font-size:12px; color:var(--text2); display:flex; flex-direction:column; gap:3px; }
    .cfg { display:flex; gap:14px; flex-wrap:wrap; align-items:flex-end; margin:10px 0; } .cfg label { display:flex; flex-direction:column; gap:3px; font-size:12px; color:var(--text2); }
    .film { border:1px solid var(--line2); border-radius:6px; overflow-x:auto; background:#f4f7fc; }
    .film svg { display:block; } .layout { display:grid; grid-template-columns: minmax(0,1fr) minmax(0,280px); gap:16px; align-items:start; } @media (max-width: 800px) { .layout { grid-template-columns: 1fr; } }
    .stat { display:flex; justify-content:space-between; padding:7px 0; border-bottom:1px solid var(--line); font-size:13px; } .stat b { font-variant-numeric:tabular-nums; } .sub { color:var(--text2); font-size:12px; }
    .x { padding:6px 10px; } .legend { display:flex; gap:10px; flex-wrap:wrap; font-size:12px; margin:8px 0; } .legend i { display:inline-block; width:10px; height:10px; border-radius:2px; margin-right:4px; }`],
  template: `<div class="card"><h2 style="margin:0">Nidation sur film DTF</h2>
    <div class="sub">Placez vos motifs sur le rouleau de film : le calcul donne la longueur de film, le taux d'utilisation et une estimation du temps d'impression.</div>
    <div class="cfg">
      <label>Largeur du film (cm)<input type="number" min="20" max="120" [(ngModel)]="film" style="width:90px" /></label>
      <label>Marge (cm)<input type="number" min="0" max="5" step="0.5" [(ngModel)]="margin" style="width:70px" /></label>
      <label>Espace entre motifs (cm)<input type="number" min="0" max="10" step="0.5" [(ngModel)]="gap" style="width:90px" /></label>
      <label>Vitesse (m²/h)<input type="number" min="1" max="30" [(ngModel)]="speed" style="width:80px" /></label>
      <label style="flex-direction:row;align-items:center;gap:6px"><input type="checkbox" [(ngModel)]="rotate" />rotation 90° autorisée</label>
    </div>
    @for (it of items; track $index) {
      <div class="row">
        <label>Motif<input [(ngModel)]="it.label" maxlength="40" /></label>
        <label>Largeur (cm)<input type="number" min="1" max="300" [(ngModel)]="it.widthCm" /></label>
        <label>Hauteur (cm)<input type="number" min="1" max="300" [(ngModel)]="it.heightCm" /></label>
        <label>Quantité<input type="number" min="1" max="2000" [(ngModel)]="it.qty" /></label>
        <button class="x secondary" (click)="remove($index)" [disabled]="items.length < 2" aria-label="Retirer ce motif">✕</button>
      </div>
    }
    <div style="display:flex;gap:10px;margin:8px 0 12px"><button class="secondary" (click)="add()">+ Ajouter un motif</button><button (click)="run()">Calculer la nidation</button></div>
    @if (error()) { <div class="error" role="alert">{{ error() }}</div> }
    @if (r(); as x) {
      <div class="layout">
        <div>
          <div style="display:flex;gap:10px;align-items:center;font-size:12px;color:var(--text2);margin-bottom:6px">Zoom<input type="range" min="1" max="10" step="0.5" [(ngModel)]="zoom" style="width:160px" /> {{ zoom }} px/cm · film déroulé de gauche à droite</div>
          <div class="film" data-testid="film"><svg [attr.viewBox]="'0 0 ' + x.filmLengthCm + ' ' + x.filmWidthCm" [style.width.px]="x.filmLengthCm * zoom" [style.height.px]="x.filmWidthCm * zoom">
            <rect x="0" y="0" [attr.width]="x.filmLengthCm" [attr.height]="x.filmWidthCm" fill="#fff"/>
            @for (p of x.placements; track $index) { <rect [attr.x]="p.y" [attr.y]="p.x" [attr.width]="p.h" [attr.height]="p.w" [attr.fill]="color(p.item)" fill-opacity=".85" stroke="#fff" stroke-width=".25" rx=".8"/> }
            <rect x="0" y="0" [attr.width]="x.filmLengthCm" [attr.height]="x.filmWidthCm" fill="none" stroke="#5b6675" stroke-width=".6"/>
          </svg></div>
          <div class="legend">@for (it of used(); track $index) { <span><i [style.background]="color($index)"></i>{{ it.label }} ({{ it.widthCm }} × {{ it.heightCm }} cm)</span> }</div>
          @if (x.truncated) { <div class="sub">Dessin limité aux 400 premières pièces (les chiffres tiennent compte de toutes).</div> }
        </div>
        <div>
          <div class="stat"><span>Pièces posées</span><b>{{ x.pieces }}</b></div>
          <div class="stat"><span>Longueur de film</span><b>{{ (x.filmLengthCm / 100).toFixed(2) }} m</b></div>
          <div class="stat"><span>Surface de film</span><b>{{ x.filmAreaM2 }} m²</b></div>
          <div class="stat"><span>Taux d'utilisation</span><b>{{ x.utilizationPercent }} %</b></div>
          <div class="stat"><span>Chute</span><b>{{ (x.wasteCm2 / 10000).toFixed(2) }} m²</b></div>
          <div class="stat"><span>Temps d'impression estimé</span><b>{{ x.printMinutes }} min</b></div>
          <div class="stat"><span>Encre estimée</span><b>{{ x.inkMl }} mL</b></div>
          <p class="sub">{{ x.model }}</p>
        </div>
      </div>
    }</div>`,
})
export class NestingComponent {
  private api = inject(ApiService);
  zoom = 3; film = 58; margin = 1; gap = 1; speed = 6; rotate = true;
  items = [{ label: 'Face A4', widthCm: 21, heightCm: 29.7, qty: 24 }, { label: 'Logo poitrine', widthCm: 10, heightCm: 10, qty: 60 }, { label: 'Dos 28 × 35', widthCm: 28, heightCm: 35, qty: 12 }, { label: 'Manche', widthCm: 8, heightCm: 8, qty: 48 }];
  r = signal<any>(null); error = signal(''); used = signal<any[]>([]);
  color(i: number) { return COLORS[i % COLORS.length]; }
  add() { this.items.push({ label: 'Motif ' + (this.items.length + 1), widthCm: 15, heightCm: 15, qty: 10 }); }
  remove(i: number) { this.items.splice(i, 1); }
  run() {
    const body = { filmWidthCm: +this.film, marginCm: +this.margin, gapCm: +this.gap, printSpeedM2h: +this.speed, allowRotation: this.rotate, items: this.items.map(i => ({ label: i.label, widthCm: +i.widthCm, heightCm: +i.heightCm, qty: +i.qty })) };
    this.api.post('/api/twin/nesting', body).subscribe({ next: (x: any) => { this.r.set(x); this.used.set(this.items.map(i => ({ ...i }))); this.error.set(''); }, error: e => { this.r.set(null); this.error.set(errorText(e)); } });
  }
}
