import { ORDER_STEPS } from './domain';

export type Section = 'attention' | 'machines' | 'production' | 'quality' | 'orders' | 'stock';
export type Tone = 'bad' | 'warn' | 'ok';

/** What each role needs first (order = on-screen order). Multi-role users get the union, driven by the highest-ranked role. */
const PLAN: Record<string, Section[]> = {
  ADMIN: ['attention', 'machines', 'production', 'quality', 'orders'],
  MANAGER: ['attention', 'machines', 'production', 'quality', 'orders'],
  PRODUCTION_MANAGER: ['attention', 'production', 'machines', 'quality', 'stock'],
  SALES: ['orders', 'attention', 'production'],
  OPERATOR: ['machines', 'attention', 'production'],
  MAINTENANCE: ['machines', 'attention'],
  WAREHOUSE: ['stock', 'attention'],
  QUALITY: ['quality', 'attention', 'production'],
};
const RANK = ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'SALES', 'OPERATOR', 'MAINTENANCE', 'WAREHOUSE', 'QUALITY'];

export function dashboardPlan(roles: string[]): Section[] {
  const out: Section[] = [];
  for (const r of RANK) if (roles.includes(r)) for (const s of PLAN[r]) if (!out.includes(s)) out.push(s);
  return out;
}

export interface Attention { key: string; tone: Tone; count: number; title: string; detail: string }
export interface DashData {
  o?: Record<string, number> | null; p?: any; q?: any; late?: any[]; alerts?: any[]; machines?: any[] | null; pareto?: any[];
}
const plural = (n: number, one: string, many: string) => (n > 1 ? many : one);

/** Things that need a human first, worst first. Pure: only counts what the data actually says. */
export function buildAttention(d: DashData): Attention[] {
  const out: Attention[] = [];
  const late = d.late?.length ?? Number(d.p?.late ?? 0);
  if (late > 0) out.push({ key: 'late', tone: 'bad', count: late, title: plural(late, 'ordre de fabrication en retard', 'ordres de fabrication en retard'),
    detail: (d.late ?? []).slice(0, 3).map(x => x.reference).filter(Boolean).join(' · ') });
  const down = (d.machines ?? []).filter(m => !m.stale && (m.status === 'ERROR' || m.status === 'STOPPED'));
  if (down.length) out.push({ key: 'machines', tone: 'bad', count: down.length, title: plural(down.length, 'machine en alarme', 'machines en alarme'), detail: down.map(m => m.name).slice(0, 3).join(' · ') });
  const rej = Number(d.q?.rejectRate);
  if (Number.isFinite(rej) && rej > 0.05) out.push({ key: 'reject', tone: 'warn', count: Math.round(rej * 1000) / 10, title: 'de rebut, au-dessus du seuil de 5 %', detail: (d.pareto ?? [])[0]?.type ? `Premier défaut : ${d.pareto![0].type}` : '' });
  const al = d.alerts?.length ?? 0;
  if (al > 0) out.push({ key: 'stock', tone: 'warn', count: al, title: plural(al, 'article sous le seuil de stock', 'articles sous le seuil de stock'), detail: (d.alerts ?? []).slice(0, 3).map(a => a.name ?? a.sku).filter(Boolean).join(' · ') });
  const off = (d.machines ?? []).filter(m => m.stale).length;
  if (off > 0) out.push({ key: 'offline', tone: 'warn', count: off, title: plural(off, 'machine hors ligne', 'machines hors ligne'), detail: '' });
  return out.sort((a, b) => (a.tone === b.tone ? 0 : a.tone === 'bad' ? -1 : 1));
}

/** One calm sentence for the top of the screen. */
export function headline(att: Attention[]): string {
  if (att.length === 0) return 'Rien d’urgent. L’atelier tourne.';
  const bad = att.filter(a => a.tone === 'bad').length;
  const n = att.length;
  return `${n} ${plural(n, 'point demande', 'points demandent')} votre attention${bad ? `, dont ${bad} ${plural(bad, 'urgent', 'urgents')}` : ''}.`;
}

export interface Seg { key: string; count: number; share: number }
/** Orders by step in workflow order, as shares of the total (cancelled orders are left out). */
export function orderFlow(stats: Record<string, number> | null | undefined): { total: number; segs: Seg[] } {
  const raw = ORDER_STEPS.map(k => ({ key: k as string, count: Number(stats?.[k] ?? 0) }));
  const total = raw.reduce((a, s) => a + s.count, 0);
  return { total, segs: raw.filter(s => s.count > 0).map(s => ({ ...s, share: total ? s.count / total : 0 })) };
}

export function machineSummary(ms: any[] | null | undefined) {
  const list = ms ?? []; const live = list.filter(m => !m.stale);
  return { total: list.length, running: live.filter(m => m.status === 'RUNNING').length, alarms: live.filter(m => m.status === 'ERROR' || m.status === 'STOPPED').length, offline: list.length - live.length };
}
export type MachineState = 'running' | 'alarm' | 'idle' | 'offline';
export const machineState = (m: any): MachineState => (m.stale ? 'offline' : m.status === 'RUNNING' ? 'running' : m.status === 'ERROR' || m.status === 'STOPPED' ? 'alarm' : 'idle');

/** Ring geometry: stroke-dash length for a 0..1 rate. */
export const ringDash = (rate: number, radius: number) => { const c = 2 * Math.PI * radius; const r = Math.min(1, Math.max(0, Number.isFinite(rate) ? rate : 0)); return { circumference: c, filled: c * r }; };
export const fmtPct = (v: number) => (v * 100).toFixed(1).replace('.', ',') + ' %';
