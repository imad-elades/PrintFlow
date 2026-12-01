import { Component, Input } from '@angular/core';
import { SHAPES, PHOTOS, hexOf } from './garment';

let uid = 0;
/** Garment illustration with fabric shading, seams and an optional printed design (text and/or image). */
@Component({
  selector: 'pf-garment', standalone: true,
  styles: [`:host { display:block; }   .ph { position:relative; width:100%; max-height:100%; margin:auto; container-type:inline-size; border-radius:8px; overflow:hidden; background:#ddd; } .ph > img { width:100%; height:100%; object-fit:cover; object-position:center 30%; display:block; user-select:none; }
  .tint { position:absolute; inset:0; mix-blend-mode:multiply; opacity:.82; pointer-events:none; }
  .zone { position:absolute; display:flex; flex-direction:column; align-items:center; justify-content:center; overflow:hidden; text-align:center; line-height:1.05; mix-blend-mode:normal; }
  .zone .logo { max-width:100%; max-height:62%; object-fit:contain; } .zone .txt { font-weight:800; white-space:nowrap; text-shadow:0 0 1px #0004; }
  svg { width:100%; height:100%; display:block; overflow:visible; } .fill { transition:fill .3s; }`],
  template: `
  @if (photo && !broken) {
    <div class="ph" [style.aspect-ratio]="cover ? null : photo.ratio" [style.height]="cover ? '100%' : null">
      <img [src]="'assets/products/' + photo.file" [alt]="'Photo ' + category" (error)="broken = true" draggable="false">
      @if (photo.tint && !isWhite) { <div class="tint" [style.background]="hex"></div> }
      <div class="zone" [style.left.%]="photo.zone.x * 100" [style.top.%]="photo.zone.y * 100 + dy / 4" [style.width.%]="photo.zone.w * 100" [style.height.%]="photo.zone.h * 100">
        @if (img) { <img class="logo" [src]="img" alt=""> }
        @if (text) { <span class="txt" [style.color]="textColor" [style.font-family]="font" [style.font-size.cqw]="fsize">{{ text }}</span> }
      </div>
    </div>
  } @else {
  <svg viewBox="0 0 200 220" role="img" [attr.aria-label]="'Aperçu ' + category">
    <defs>
      <linearGradient [attr.id]="id + 's'" x1="0" x2="1" y1="0" y2="0"><stop offset="0" stop-color="#000" stop-opacity=".16"/><stop offset=".28" stop-color="#fff" stop-opacity=".10"/><stop offset=".62" stop-color="#000" stop-opacity="0"/><stop offset="1" stop-color="#000" stop-opacity=".20"/></linearGradient>
      <linearGradient [attr.id]="id + 'v'" x1="0" x2="0" y1="0" y2="1"><stop offset="0" stop-color="#fff" stop-opacity=".12"/><stop offset="1" stop-color="#000" stop-opacity=".12"/></linearGradient>
      <clipPath [attr.id]="id + 'c'"><path [attr.d]="shape.body"/></clipPath>
    </defs>
    <ellipse cx="100" cy="212" rx="58" ry="5" fill="#1f1b16" opacity=".12"/>
    <path class="fill" [attr.d]="shape.body" [attr.fill]="hex"/>
    <g [attr.clip-path]="'url(#' + id + 'c)'">
      <rect width="200" height="220" [attr.fill]="'url(#' + id + 's)'"/><rect width="200" height="220" [attr.fill]="'url(#' + id + 'v)'"/>
      <path d="M62 150 Q70 170 64 200 M138 150 Q130 172 138 200 M90 120 Q100 130 112 122" stroke="#000" stroke-opacity=".08" stroke-width="3" fill="none" stroke-linecap="round"/>
    </g>
    @if (shape.extra) { <path [attr.d]="shape.extra" fill="none" stroke="#000" stroke-opacity=".22" stroke-width="1.6" stroke-linecap="round"/> }
    <path [attr.d]="shape.body" fill="none" stroke="#000" stroke-opacity=".28" stroke-width="1.4" stroke-linejoin="round"/>
    <path [attr.d]="shape.body" fill="none" stroke="#fff" stroke-opacity=".35" stroke-width="1" stroke-dasharray="2 3" transform="translate(0 0) scale(.985) translate(1.5 2)"/>
    <g [attr.transform]="'translate(0,' + dy + ')'">
      @if (img) { <image [attr.href]="img" [attr.x]="shape.zone.x" [attr.y]="shape.zone.y" [attr.width]="shape.zone.w" [attr.height]="shape.zone.h * 0.6" preserveAspectRatio="xMidYMid meet"/> }
      @if (text) { <text [attr.x]="shape.zone.x + shape.zone.w / 2" [attr.y]="shape.zone.y + shape.zone.h * (img ? 0.88 : 0.5)" text-anchor="middle" [attr.fill]="textColor" [style.font-family]="font" font-weight="700" [attr.font-size]="size" style="paint-order:stroke" stroke="#00000022" stroke-width=".4">{{ text }}</text> }
    </g>
  </svg>
  }`,
})
export class GarmentComponent {
  @Input() category = 'TSHIRT'; @Input() color = 'Blanc'; @Input() text = ''; @Input() textColor = '#ffffff'; @Input() font = 'Arial, sans-serif';
  @Input() img = ''; @Input() dy = 0;
  @Input() cover = false;
  broken = false;
  get photo() { return PHOTOS[this.category]; }
  get isWhite() { return /blanc|white/i.test(this.color); }
  get fsize() { return Math.max(2.5, Math.min(9, (this.photo.zone.w * 100 * 0.92) / (Math.max(this.text.length, 3) * 0.62))); }
  id = 'g' + (++uid);
  get shape() { return SHAPES[this.category] ?? SHAPES['TSHIRT']; }
  get hex() { return hexOf(this.color); }
  get size() { return Math.max(9, Math.min(20, 130 / Math.max(this.text.length, 6) * 1.5)); }
}
