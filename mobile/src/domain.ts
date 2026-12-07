/** Pure business helpers (unit-tested). Same rules as the web app and the backend. */
export const EMP = ['ADMIN', 'MANAGER', 'SALES', 'PRODUCTION_MANAGER', 'OPERATOR', 'WAREHOUSE', 'QUALITY', 'MAINTENANCE'] as const;

export function parseJwt(token: string): Record<string, any> {
  try {
    const p = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    const json = typeof atob === 'function' ? atob(p) : Buffer.from(p, 'base64').toString('binary');
    return JSON.parse(decodeURIComponent(json.split('').map(c => '%' + c.charCodeAt(0).toString(16).padStart(2, '0')).join('')));
  } catch { return {}; }
}
export const rolesOf = (token: string): string[] =>
  (parseJwt(token).realm_access?.roles ?? []).filter((r: string) => r.startsWith('ROLE_')).map((r: string) => r.slice(5));
export const isStaff = (roles: string[]) => roles.some(r => (EMP as readonly string[]).includes(r));
export const hasAny = (roles: string[], ...want: string[]) => want.some(r => roles.includes(r));

export const discount = (q: number) => (q >= 100 ? 0.10 : q >= 50 ? 0.05 : 0);
export const unitPrice = (base: number, extra: number, qty: number) => Math.round((base + extra) * (1 - discount(qty)) * 100) / 100;
export const money = (n: number | string | null | undefined) => (Number(n ?? 0)).toLocaleString('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 }) + ' MAD';

export const ORDER_STEPS = ['DRAFT', 'CONFIRMED', 'IN_PRODUCTION', 'QUALITY_CHECK', 'READY', 'SHIPPED', 'DELIVERED'] as const;
export const ORDER_LABEL: Record<string, string> = { DRAFT: 'Reçue', CONFIRMED: 'Confirmée', IN_PRODUCTION: 'En fabrication', QUALITY_CHECK: 'Contrôle qualité', READY: 'Prête', SHIPPED: 'Expédiée', DELIVERED: 'Livrée', CANCELLED: 'Annulée' };
export const CATEGORY_LABEL: Record<string, string> = { TSHIRT: 'Tee-shirts', HOODIE: 'Sweats', POLO: 'Polos', WORKWEAR: 'Vêtements de travail', CAP: 'Casquettes', TOTE: 'Sacs tote', FABRIC: 'Tissus' };
export const MACHINE_LABEL: Record<string, string> = { RUNNING: 'En marche', IDLE: 'Au repos', ERROR: 'En erreur', STOPPED: 'Arrêtée', MAINTENANCE: 'Maintenance' };
export const TASK_LABEL: Record<string, string> = { PENDING: 'À faire', READY: 'Prête', IN_PROGRESS: 'En cours', DONE: 'Terminée', COMPLETED: 'Terminée', PAUSED: 'En pause' };
export const stepIndex = (status: string) => ORDER_STEPS.indexOf(status as any);

export interface CartLine { variantId: string; label: string; qty: number; unit: number; design: { text: string; placement: string }; }
export const cartTotal = (c: CartLine[]) => Math.round(c.reduce((s, l) => s + l.qty * l.unit, 0) * 100) / 100;
export const orderPayload = (c: CartLine[], requiredDate: string | null) => ({
  requiredDate, notes: 'Commande mobile',
  items: c.map(l => ({ productVariantId: l.variantId, quantity: l.qty, customizationNotes: 'DESIGN ' + JSON.stringify(l.design) })),
});
/** Luhn check for the test-card form (the server still validates). */
export function luhn(num: string): boolean {
  const d = num.replace(/\s/g, ''); if (!/^\d{12,19}$/.test(d)) return false;
  let s = 0; d.split('').reverse().forEach((ch, i) => { let n = +ch; if (i % 2) { n *= 2; if (n > 9) n -= 9; } s += n; }); return s % 10 === 0;
}

/** Quality inspection body (same rule as the server and the workshop simulation: more than 10 % defects fails). Throws a French message on invalid input. */
export function inspectionPayload(of: { id: string; orderId?: string } | null, inspected: number, defects: number) {
  if (!of) throw new Error('Choisissez un ordre de fabrication.');
  if (!Number.isInteger(inspected) || inspected <= 0) throw new Error('Pièces contrôlées : entier > 0.');
  if (!Number.isInteger(defects) || defects < 0 || defects > inspected) throw new Error('Défauts : entre 0 et le nombre de pièces contrôlées.');
  const result = defects * 10 > inspected ? 'FAILED' : 'PASSED';
  const body: any = { productionOrderId: of.id, inspectedQuantity: inspected, defectQuantity: defects, result, comments: 'Contrôle mobile' };
  if (of.orderId) body.orderId = of.orderId;
  if (defects) body.defects = [{ defectType: 'PRINT_MISALIGNMENT', quantity: defects, description: 'Saisi sur mobile' }];
  return body;
}

/** Default pieces available to complete an operation (RG11: previous operation goodQuantity, else plannedQuantity). */
export function availableOpQty(op: { availableQuantity?: number | null; plannedQuantity?: number | null } | null | undefined): number {
  const v = op?.availableQuantity ?? op?.plannedQuantity ?? 0;
  return Number.isFinite(Number(v)) ? Number(v) : 0;
}
