import { Component, Input } from '@angular/core';

/** Dashboard gauge: 240° arc with green / amber / red zones, animated needle, big value and unit. Pure SVG. */
@Component({
  selector: 'pf-gauge', standalone: true,
  styles: [`:host { display:block; text-align:center; } svg { width:100%; max-width:150px; height:auto; overflow:visible; }
    .needle { transform-origin:60px 60px; transition: transform .9s cubic-bezier(.3,1.4,.5,1); } .val { font:700 17px var(--font, Inter, sans-serif); fill:var(--text,#1c2430); }
    .unit { font:500 8.5px Inter, sans-serif; fill:var(--text2,#5b6675); } .lbl { font:600 11px Inter, sans-serif; color:var(--text2,#5b6675); margin-top:-6px; } .tick { font:500 7px Inter, sans-serif; fill:var(--text2,#5b6675); }`],
  template: `<svg viewBox="0 0 120 100" role="img" [attr.aria-label]="label + ' : ' + shown + ' ' + unit">
    <path [attr.d]="arc(0, 1)" fill="none" stroke="var(--line,#dde1e7)" stroke-width="9" stroke-linecap="round"/>
    @for (z of zones; track $index) { <path [attr.d]="arc(z.a, z.b)" fill="none" [attr.stroke]="z.c" stroke-width="9" opacity=".9"/> }
    @for (t of ticks; track t.f) { <line [attr.x1]="t.x1" [attr.y1]="t.y1" [attr.x2]="t.x2" [attr.y2]="t.y2" stroke="var(--text2,#5b6675)" stroke-width=".8"/> }
    <text class="tick" [attr.x]="pt(0, 52).x" [attr.y]="pt(0, 52).y + 8" text-anchor="middle">{{ r(min) }}</text>
    <text class="tick" [attr.x]="pt(1, 52).x" [attr.y]="pt(1, 52).y + 8" text-anchor="middle">{{ r(max) }}</text>
    <g class="needle" [style.transform]="'rotate(' + angle + 'deg)'"><polygon points="58.5,60 61.5,60 60,22" fill="var(--text,#1c2430)"/><circle cx="60" cy="60" r="5" fill="var(--text,#1c2430)"/><circle cx="60" cy="60" r="1.8" fill="var(--surface,#fff)"/></g>
    <text class="val" x="60" y="88" text-anchor="middle">{{ shown }}</text><text class="unit" x="60" y="98" text-anchor="middle">{{ unit }}</text>
  </svg><div class="lbl">{{ label }}</div>`,
})
export class GaugeComponent {
  @Input() value: number | null | undefined = null; @Input() min = 0; @Input() max = 100; @Input() warn?: number; @Input() crit?: number;
  @Input() unit = ''; @Input() label = ''; @Input() decimals = 0;
  /** Needle angle in degrees, -120 (min) .. +120 (max). */
  get angle() { const v = this.value; if (v == null || isNaN(v)) return -120; return -120 + 240 * Math.max(0, Math.min(1, (v - this.min) / (this.max - this.min))); }
  get shown() { return this.value == null || isNaN(this.value) ? '–' : this.value.toFixed(this.decimals); }
  private f(v: number) { return Math.max(0, Math.min(1, (v - this.min) / (this.max - this.min))); }
  get zones() {
    const w = this.warn != null ? this.f(this.warn) : 1, c = this.crit != null ? this.f(this.crit) : 1;
    const z = [{ a: 0, b: Math.min(w, c), c: '#2f9e6b' }];
    if (w < c) z.push({ a: w, b: c, c: '#d9a21b' });
    if (c < 1) z.push({ a: c, b: 1, c: '#c23a3a' });
    return z;
  }
  get ticks() { return [0, .25, .5, .75, 1].map(f => { const a = pt(f, 40), b = pt(f, 46); return { f, x1: a.x, y1: a.y, x2: b.x, y2: b.y }; }); }
  pt = pt; r = (v: number) => Math.round(v);
  arc(a: number, b: number) { const p = pt(a, 50), q = pt(b, 50); const large = (b - a) * 240 > 180 ? 1 : 0; return `M ${p.x} ${p.y} A 50 50 0 ${large} 1 ${q.x} ${q.y}`; }
}
function pt(f: number, r: number) { const a = (-210 + 240 * f) * Math.PI / 180; return { x: +(60 + r * Math.cos(a)).toFixed(2), y: +(60 + r * Math.sin(a)).toFixed(2) }; }
