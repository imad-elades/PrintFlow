import { Component, inject } from '@angular/core';
import { ThemeMode, ThemeService } from '../theme.service';

@Component({
  selector: 'pf-theme-toggle', standalone: true,
  styles: [`.t { display:inline-flex; border:1px solid var(--line2); border-radius:999px; padding:2px; background:var(--surface); gap:2px; }
    .t button { background:transparent; color:var(--text2); border:0; box-shadow:none; padding:4px 10px; border-radius:999px; font-size:12px; font-weight:600; }
    .t button:hover:not(:disabled) { background:var(--surface2); color:var(--text); } .t button.on { background:var(--accent); color:#fff; }
    :host-context(aside.rail) .t { background:transparent; border-color:#ffffff33; } :host-context(aside.rail) .t button { color:#c9c0b2; } :host-context(aside.rail) .t button.on { color:#fff; }`],
  template: `<div class="t" role="group" aria-label="Thème d'affichage">
    @for (o of opts; track o[0]) { <button type="button" [class.on]="theme.mode() === o[0]" [attr.aria-pressed]="theme.mode() === o[0]" (click)="theme.set(o[0])">{{ o[1] }}</button> }
  </div>`,
})
export class ThemeToggleComponent {
  theme = inject(ThemeService);
  opts: [ThemeMode, string][] = [['system', 'Auto'], ['light', 'Clair'], ['dark', 'Sombre']];
}
