/** Garment silhouettes (SVG paths in a 200x220 box) used by the customizer preview and product cards. */
export const SHAPES: Record<string, { body: string; extra?: string; zone: { x: number; y: number; w: number; h: number } }> = {
  TSHIRT: { body: 'M70 20 L30 38 L10 80 L36 92 L48 74 L48 200 L152 200 L152 74 L164 92 L190 80 L170 38 L130 20 Q100 40 70 20Z', zone: { x: 66, y: 64, w: 68, h: 80 } },
  POLO: { body: 'M70 20 L30 38 L10 80 L36 92 L48 74 L48 200 L152 200 L152 74 L164 92 L190 80 L170 38 L130 20 L112 40 L100 30 L88 40Z', extra: 'M100 30 L100 70', zone: { x: 66, y: 72, w: 68, h: 70 } },
  HOODIE: { body: 'M72 22 L26 44 L6 120 L36 130 L48 96 L48 204 L152 204 L152 96 L164 130 L194 120 L174 44 L128 22 Q100 56 72 22Z', extra: 'M76 24 Q100 70 124 24 M84 120 L116 120 L120 160 L80 160Z', zone: { x: 68, y: 72, w: 64, h: 40 } },
  WORKWEAR: { body: 'M70 20 L28 40 L8 110 L34 120 L48 90 L48 206 L152 206 L152 90 L166 120 L192 110 L172 40 L130 20 L100 44Z', extra: 'M100 44 L100 206 M58 100 L84 100 L84 124 L58 124Z', zone: { x: 106, y: 70, w: 40, h: 40 } },
  CAP: { body: 'M30 120 Q30 40 100 40 Q170 40 170 120 L192 132 Q198 144 150 146 L100 128 L30 124Z', extra: 'M100 40 L100 124 M64 52 Q80 90 76 124 M136 52 Q120 90 124 124 M100 40 m-4 0 a4 4 0 1 0 8 0 a4 4 0 1 0 -8 0', zone: { x: 72, y: 66, w: 56, h: 36 } },
  TOTE: { body: 'M44 70 L156 70 L164 206 L36 206Z', extra: 'M70 70 Q70 24 100 24 Q130 24 130 70', zone: { x: 66, y: 104, w: 68, h: 70 } },
  FABRIC: { body: 'M22 44 Q60 30 100 44 T178 44 L172 186 Q136 200 100 186 T26 186Z', extra: 'M24 84 Q62 72 100 84 T176 84 M25 124 Q62 112 100 124 T175 124 M26 164 Q62 152 100 164 T174 164', zone: { x: 40, y: 56, w: 120, h: 120 } },
};
export const CATEGORY_LABEL: Record<string, string> = { TSHIRT: 'T-shirt', POLO: 'Polo', HOODIE: 'Hoodie', WORKWEAR: 'Vêtement de travail', CAP: 'Casquette', TOTE: 'Tote bag', FABRIC: 'Tissu au mètre' };
export const COLOR_HEX: Record<string, string> = {
  blanc: '#f4f4f1', white: '#f4f4f1', noir: '#1d1f24', black: '#1d1f24', bleu: '#2c5fb3', blue: '#2c5fb3', navy: '#1e2d52', marine: '#1e2d52',
  rouge: '#c0392b', red: '#c0392b', vert: '#2e7d4f', green: '#2e7d4f', gris: '#8b9099', grey: '#8b9099', gray: '#8b9099', jaune: '#e2b72e', yellow: '#e2b72e',
  orange: '#e67e22', rose: '#e58fb0', pink: '#e58fb0', beige: '#d8c7a6', marron: '#6b4a2f', brown: '#6b4a2f', violet: '#6b4aa5', purple: '#6b4aa5',
};
export function hexOf(name: string): string { return COLOR_HEX[(name || '').trim().toLowerCase()] ?? '#c9cfd8'; }
export const PLACEMENTS: Record<string, { label: string; dy: number }> = { chest: { label: 'Poitrine', dy: 0 }, center: { label: 'Centre', dy: 18 }, low: { label: 'Bas', dy: 36 } };
/** Same rule as the order-service pricing engine: 5% from 50 pieces, 10% from 100. */
export function discount(q: number): number { return q >= 100 ? 0.10 : q >= 50 ? 0.05 : 0; }
export function unitPrice(base: number, extra: number, qty: number): number { return Math.round((base + extra) * (1 - discount(qty)) * 100) / 100; }

/** Real product photos (see assets/products/CREDITS.md). zone = print area as fractions of the photo. tint = the photo can be recoloured (dark/neutral background). */
export const PHOTOS: Record<string, { file: string; zone: { x: number; y: number; w: number; h: number }; tint?: boolean; ratio: string }> = {
  TSHIRT: { file: 'tshirt.jpg', zone: { x: .34, y: .45, w: .30, h: .20 }, tint: true, ratio: '594/900' },
  HOODIE: { file: 'hoodie.jpg', zone: { x: .37, y: .60, w: .26, h: .10 }, ratio: '2/3' },
  POLO: { file: 'polo.jpg', zone: { x: .38, y: .57, w: .24, h: .12 }, ratio: '2/3' },
  WORKWEAR: { file: 'workwear.jpg', zone: { x: .47, y: .50, w: .19, h: .09 }, ratio: '2/3' },
  CAP: { file: 'cap.jpg', zone: { x: .40, y: .20, w: .22, h: .20 }, ratio: '800/523' },
  TOTE: { file: 'tote.jpg', zone: { x: .34, y: .52, w: .24, h: .26 }, ratio: '800/533' },
  FABRIC: { file: 'fabric.jpg', zone: { x: .30, y: .30, w: .40, h: .40 }, ratio: '800/600' },
};

/** Real colour of the garment shown in each photo; only photos with tint=true follow the chosen colour. */
export const PHOTO_BASE: Record<string, string> = { HOODIE: 'Blanc', POLO: 'Marine', WORKWEAR: 'Gris', CAP: 'Marine', TOTE: 'Beige', FABRIC: 'Blanc', TSHIRT: 'Blanc' };
export function contrastOn(hex: string): string {
  const n = parseInt(hex.slice(1), 16); const l = (0.299 * (n >> 16) + 0.587 * ((n >> 8) & 255) + 0.114 * (n & 255)) / 255;
  return l > 0.6 ? '#1f1b16' : '#ffffff';
}
