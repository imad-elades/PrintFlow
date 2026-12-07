/**
 * Role -> module matrix. Role names are the real Keycloak realm roles (without the ROLE_ prefix).
 * This only decides what to SHOW. The server (gateway + services) is the security boundary and answers 403 to anything else.
 * A user with several roles sees the union.
 */
export type Mod = 'HOME' | 'ORDERS' | 'WORKSHOP' | 'QUALITY' | 'STOCK' | 'MAINT' | 'PAYMENTS' | 'MESSAGES' | 'ALERTS' | 'AGILE' | 'PLANNING' | 'DOCS' | 'ADMIN';
export const STAFF_ROLES = ['ADMIN', 'MANAGER', 'SALES', 'PRODUCTION_MANAGER', 'OPERATOR', 'WAREHOUSE', 'QUALITY', 'MAINTENANCE'] as const;
const ALL = [...STAFF_ROLES] as string[];

export const MODULES: Record<Mod, { label: string; icon: string; roles: string[] }> = {
  HOME: { label: 'Accueil', icon: 'stats-chart-outline', roles: ALL },
  ORDERS: { label: 'Commandes', icon: 'cube-outline', roles: ['ADMIN', 'MANAGER', 'SALES', 'PRODUCTION_MANAGER', 'QUALITY'] },
  WORKSHOP: { label: 'Atelier', icon: 'construct-outline', roles: ALL },
  QUALITY: { label: 'Qualité', icon: 'shield-checkmark-outline', roles: ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'QUALITY'] },
  STOCK: { label: 'Mouvements stock', icon: 'swap-vertical-outline', roles: ['ADMIN', 'WAREHOUSE', 'PRODUCTION_MANAGER'] },
  MAINT: { label: 'Maintenance', icon: 'build-outline', roles: ['ADMIN', 'MANAGER', 'MAINTENANCE', 'OPERATOR', 'QUALITY', 'PRODUCTION_MANAGER'] },
  PAYMENTS: { label: 'Paiements', icon: 'card-outline', roles: ['ADMIN', 'MANAGER', 'SALES'] },
  MESSAGES: { label: 'Messages', icon: 'chatbubbles-outline', roles: ALL },
  ALERTS: { label: 'Alertes', icon: 'notifications-outline', roles: ALL },
  AGILE: { label: 'Agile', icon: 'albums-outline', roles: ALL },
  PLANNING: { label: 'Planning', icon: 'calendar-outline', roles: ALL },
  ADMIN: { label: 'Administration', icon: 'shield-outline', roles: ['ADMIN'] },
  DOCS: { label: 'Documents', icon: 'document-text-outline', roles: ['ADMIN', 'MANAGER', 'SALES', 'PRODUCTION_MANAGER', 'OPERATOR', 'WAREHOUSE', 'QUALITY', 'MAINTENANCE'] },
};
/** Display priority, per primary role: the first 4 modules become bottom tabs, the rest go under "Plus". */
const PRIORITY: Record<string, Mod[]> = {
  ADMIN: ['HOME', 'ORDERS', 'MESSAGES', 'ALERTS'],
  MANAGER: ['HOME', 'ORDERS', 'MESSAGES', 'ALERTS'],
  SALES: ['HOME', 'ORDERS', 'MESSAGES', 'ALERTS'],
  PRODUCTION_MANAGER: ['HOME', 'WORKSHOP', 'MESSAGES', 'ALERTS'],
  OPERATOR: ['WORKSHOP', 'MESSAGES', 'ALERTS', 'AGILE'],
  WAREHOUSE: ['STOCK', 'WORKSHOP', 'MESSAGES', 'ALERTS'],
  QUALITY: ['QUALITY', 'WORKSHOP', 'MESSAGES', 'ALERTS'],
  MAINTENANCE: ['MAINT', 'WORKSHOP', 'MESSAGES', 'ALERTS'],
};
const ORDER: Mod[] = ['HOME', 'ORDERS', 'WORKSHOP', 'QUALITY', 'STOCK', 'MAINT', 'PAYMENTS', 'MESSAGES', 'ALERTS', 'AGILE', 'PLANNING', 'DOCS', 'ADMIN'];

export const can = (roles: string[], m: Mod) => MODULES[m].roles.some(r => roles.includes(r));
/** All modules a role set may open. */
export const modulesFor = (roles: string[]): Mod[] => ORDER.filter(m => can(roles, m));
/** Split into bottom tabs (max 4, then "Plus") and the overflow list. */
export function layoutFor(roles: string[]): { tabs: Mod[]; more: Mod[] } {
  const allowed = modulesFor(roles); const tabs: Mod[] = [];
  for (const r of STAFF_ROLES) if (roles.includes(r)) for (const m of PRIORITY[r] ?? []) if (allowed.includes(m) && !tabs.includes(m) && tabs.length < 4) tabs.push(m);
  return { tabs, more: allowed.filter(m => !tabs.includes(m)) };
}
/** Documents offered per role (mirrors the document-service authorisations). */
export interface DocItem { key: string; label: string; path: string; file: string; roles: string[]; }
export const DOCS: DocItem[] = [
  { key: 'orders', label: 'Commandes (CSV)', path: '/api/documents/orders.csv', file: 'commandes.csv', roles: ['ADMIN', 'MANAGER', 'SALES'] },
  { key: 'quotes', label: 'Devis (CSV)', path: '/api/documents/quotes.csv', file: 'devis.csv', roles: ['ADMIN', 'MANAGER', 'SALES'] },
  { key: 'of', label: 'Ordres de fabrication (CSV)', path: '/api/documents/production-orders.csv', file: 'of.csv', roles: ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY'] },
  { key: 'quality', label: 'Rapport qualité (PDF)', path: '/api/documents/quality.pdf', file: 'qualite.pdf', roles: ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY'] },
  { key: 'stockpdf', label: 'État du stock (PDF)', path: '/api/documents/stock.pdf', file: 'stock.pdf', roles: ['ADMIN', 'MANAGER', 'WAREHOUSE', 'PRODUCTION_MANAGER'] },
  { key: 'stockcsv', label: 'État du stock (CSV)', path: '/api/documents/stock.csv', file: 'stock.csv', roles: ['ADMIN', 'MANAGER', 'WAREHOUSE', 'PRODUCTION_MANAGER'] },
  { key: 'planning', label: 'Planning 14 jours (PDF)', path: '/api/documents/planning.pdf', file: 'planning.pdf', roles: ALL },
];
export const docsFor = (roles: string[]) => DOCS.filter(d => d.roles.some(r => roles.includes(r)));
export const mimeOf = (file: string) => (file.endsWith('.pdf') ? 'application/pdf' : 'text/csv');
