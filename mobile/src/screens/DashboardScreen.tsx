import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Animated, Text, View } from 'react-native';
import Svg, { Circle } from 'react-native-svg';
import { Screen, Empty } from '../ui';
import { Reveal, LiveDot, Skeleton, useGrow } from '../motion';
import { get, page } from '../api';
import { useAuth } from '../auth';
import { useTheme, Theme } from '../theme';
import { ORDER_LABEL, MACHINE_LABEL } from '../domain';
import { Attention, DashData, Section, buildAttention, dashboardPlan, fmtPct, headline, machineSummary, machineState, orderFlow, ringDash } from '../dashboardUtil';

const safe = async <T,>(p: Promise<T>): Promise<T | null> => { try { return await p; } catch { return null; } };
const AnimatedCircle = Animated.createAnimatedComponent(Circle);
const SERIF = 'serif';
const toneColor = (t: Theme, tone: 'bad' | 'warn' | 'ok') => (tone === 'bad' ? t.bad : tone === 'warn' ? t.warn : t.ok);

const Eyebrow = ({ children }: { children: React.ReactNode }) => { const t = useTheme(); return <Text style={{ color: t.text2, fontSize: 11, letterSpacing: 1.4, fontWeight: '700', textTransform: 'uppercase' }}>{children}</Text>; };
const Rule = () => { const t = useTheme(); return <View style={{ height: 1, backgroundColor: t.line }} />; };
const Block = ({ title, aside, children }: { title: string; aside?: string; children: React.ReactNode }) => {
  const t = useTheme();
  return <View style={{ marginTop: 26 }}><View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'baseline', marginBottom: 10 }}><Eyebrow>{title}</Eyebrow>{aside ? <Text style={{ color: t.text2, fontSize: 12 }}>{aside}</Text> : null}</View>{children}</View>;
};

/** Things to handle first: large serif figure, one line of why, a tone bar on the left. Calm empty state when nothing is wrong. */
function AttentionList({ items }: { items: Attention[] }) {
  const t = useTheme();
  if (!items.length) return <View style={{ borderLeftWidth: 3, borderLeftColor: t.ok, paddingLeft: 12, paddingVertical: 4 }}><Text style={{ color: t.ink, fontSize: 15 }}>Aucun retard, aucune alerte stock, qualité dans le seuil.</Text></View>;
  return <View>{items.map((a, i) => <View key={a.key}>{i > 0 && <Rule />}
    <View style={{ flexDirection: 'row', alignItems: 'center', paddingVertical: 12 }}>
      <View style={{ width: 3, alignSelf: 'stretch', backgroundColor: toneColor(t, a.tone), borderRadius: 2, marginRight: 14 }} />
      <Text style={{ width: 54, color: toneColor(t, a.tone), fontSize: 34, fontFamily: SERIF, fontWeight: '700' }}>{a.count}</Text>
      <View style={{ flex: 1 }}><Text style={{ color: t.ink, fontSize: 15, fontWeight: '600' }}>{a.title}</Text>{a.detail ? <Text style={{ color: t.text2, fontSize: 13, marginTop: 2 }}>{a.detail}</Text> : null}</View>
    </View></View>)}</View>;
}

/** The floor, as a list: one line per machine, a live dot only moves when the machine runs. */
function MachineList({ machines }: { machines: any[] }) {
  const t = useTheme();
  const col = (s: ReturnType<typeof machineState>) => (s === 'running' ? t.ok : s === 'alarm' ? t.bad : t.text2);
  return <View>{machines.map((m, i) => { const s = machineState(m); return <View key={m.id ?? m.code}>{i > 0 && <Rule />}
    <View style={{ flexDirection: 'row', alignItems: 'center', paddingVertical: 9 }}>
      <LiveDot color={col(s)} pulse={s === 'running'} />
      <View style={{ flex: 1, marginLeft: 8 }}><Text style={{ color: t.ink, fontSize: 15, fontWeight: '600' }}>{m.name}</Text>
        <Text style={{ color: s === 'alarm' ? t.bad : t.text2, fontSize: 12, marginTop: 1 }}>{s === 'offline' ? 'Hors ligne' : MACHINE_LABEL[m.status] ?? m.status}{m.type ? ` · ${m.type}` : ''}</Text></View>
      <Text style={{ color: t.ink, fontSize: 15, fontVariant: ['tabular-nums'] }}>{m.temperature != null ? `${m.temperature} °C` : '–'}</Text>
    </View></View>; })}</View>;
}

/** Orders as one line of work in progress: widths are real shares, only the step "En fabrication" takes the accent. */
function Flow({ stats }: { stats: Record<string, number> }) {
  const t = useTheme(); const g = useGrow(800); const { total, segs } = orderFlow(stats);
  if (!total) return <Text style={{ color: t.text2 }}>Aucune commande en cours.</Text>;
  const tint = (k: string, i: number) => (k === 'IN_PRODUCTION' ? t.accent : k === 'DELIVERED' ? t.ok + '77' : t.ink + (['55', '88', '33', '66'][i % 4]));
  return <View>
    <View style={{ flexDirection: 'row', height: 14, borderRadius: 3, overflow: 'hidden', gap: 2 }}>
      {segs.map((s, i) => <Animated.View key={s.key} style={{ flexGrow: s.share, flexBasis: 0, backgroundColor: tint(s.key, i), opacity: g, transform: [{ scaleY: g.interpolate({ inputRange: [0, 1], outputRange: [0.2, 1] }) }] }} />)}
    </View>
    <View style={{ flexDirection: 'row', flexWrap: 'wrap', marginTop: 12, columnGap: 18, rowGap: 6 }}>
      {segs.map((s, i) => <View key={s.key} style={{ flexDirection: 'row', alignItems: 'center' }}><View style={{ width: 8, height: 8, borderRadius: 2, backgroundColor: tint(s.key, i), marginRight: 6 }} />
        <Text style={{ color: t.text2, fontSize: 12 }}>{ORDER_LABEL[s.key] ?? s.key} <Text style={{ color: t.ink, fontWeight: '700' }}>{s.count}</Text></Text></View>)}
    </View></View>;
}

/** Conformity ring that draws once, with the numbers a quality lead reads next to it. */
function QualityRing({ q, pareto }: { q: any; pareto: any[] }) {
  const t = useTheme(); const g = useGrow(1000); const R = 46; const rate = Number(q.conformityRate); const { circumference, filled } = ringDash(rate, R);
  const rej = Number(q.rejectRate); const ok = Number.isFinite(rej) && rej <= 0.05; const c = ok ? t.ok : t.warn;
  return <View style={{ flexDirection: 'row', alignItems: 'center' }}>
    <View style={{ width: 112, height: 112, alignItems: 'center', justifyContent: 'center' }}>
      <Svg width={112} height={112} viewBox="0 0 112 112" style={{ position: 'absolute' }}>
        <Circle cx={56} cy={56} r={R} stroke={t.surface2} strokeWidth={9} fill="none" />
        <AnimatedCircle cx={56} cy={56} r={R} stroke={c} strokeWidth={9} fill="none" strokeLinecap="round" rotation={-90} originX={56} originY={56}
          strokeDasharray={`${circumference}`} strokeDashoffset={g.interpolate({ inputRange: [0, 1], outputRange: [circumference, circumference - filled] }) as any} />
      </Svg>
      <Text style={{ color: t.ink, fontSize: 22, fontFamily: SERIF, fontWeight: '700' }}>{fmtPct(rate)}</Text><Text style={{ color: t.text2, fontSize: 11 }}>conformes</Text>
    </View>
    <View style={{ flex: 1, marginLeft: 18 }}>
      <Text style={{ color: ok ? t.text2 : t.warn, fontSize: 13 }}>Rebut <Text style={{ color: ok ? t.ink : t.warn, fontWeight: '700' }}>{fmtPct(rej)}</Text> · seuil 5 %</Text>
      <Text style={{ color: t.text2, fontSize: 13, marginTop: 3 }}>{q.defectTotal ?? 0} défauts sur {q.inspectedTotal ?? 0} pièces</Text>
      {pareto.slice(0, 3).map(p => <Text key={p.type} style={{ color: t.ink, fontSize: 13, marginTop: 6 }}>{p.type} <Text style={{ color: t.text2 }}>· {p.quantity}</Text></Text>)}
    </View></View>;
}

function StockList({ alerts }: { alerts: any[] }) {
  const t = useTheme();
  if (!alerts.length) return <Text style={{ color: t.text2 }}>Aucun article sous le seuil.</Text>;
  return <View>{alerts.slice(0, 8).map((a, i) => <View key={a.id ?? a.sku ?? i}>{i > 0 && <Rule />}
    <View style={{ flexDirection: 'row', justifyContent: 'space-between', paddingVertical: 9 }}>
      <View style={{ flex: 1 }}><Text style={{ color: t.ink, fontSize: 15, fontWeight: '600' }}>{a.name ?? a.sku}</Text>{a.sku && a.name ? <Text style={{ color: t.text2, fontSize: 12 }}>{a.sku}</Text> : null}</View>
      <Text style={{ color: t.warn, fontSize: 15, fontWeight: '700' }}>{a.available ?? a.onHand ?? '–'}<Text style={{ color: t.text2, fontWeight: '400' }}>{a.minThreshold != null ? ` / ${a.minThreshold}` : ''}</Text></Text>
    </View></View>)}</View>;
}

export function DashboardScreen() {
  const { roles, username } = useAuth(); const t = useTheme();
  const [d, setD] = useState<DashData | null>(null); const [ref, setRef] = useState(false);
  const load = useCallback(async () => {
    setRef(true);
    const [o, p, q, l, a, pa, tw] = await Promise.all([safe(get('/api/orders/stats')), safe(get('/api/production-orders/stats')), safe(get('/api/quality/kpis')), safe(get('/api/production-orders/late')), safe(get('/api/stock-alerts')), safe(get('/api/quality/pareto')), safe(get('/api/twin/state'))]);
    setD({ o: o as any, p, q, late: l ? page(l) : undefined, alerts: a ? page(a) : undefined, pareto: Array.isArray(pa) ? pa : [], machines: (tw as any)?.machines ?? null }); setRef(false);
  }, []);
  useEffect(() => { load(); const id = setInterval(load, 30000); return () => clearInterval(id); }, [load]);
  const plan = useMemo(() => dashboardPlan(roles), [roles]);
  const att = useMemo(() => (d ? buildAttention(d) : []), [d]);
  const today = new Date().toLocaleDateString('fr-FR', { weekday: 'long', day: 'numeric', month: 'long' });
  const head = <View><Eyebrow>{today} · Atelier</Eyebrow>
    <Text accessibilityRole="header" style={{ color: t.ink, fontSize: 32, fontFamily: SERIF, fontWeight: '700', marginTop: 6 }}>Bonjour {username}</Text></View>;
  if (!d) return <Screen>{head}<View style={{ marginTop: 18, gap: 12 }}><Skeleton height={18} style={{ width: '70%' }} /><Skeleton height={64} /><Skeleton height={64} /><Skeleton height={120} /></View></Screen>;
  const has: Record<Section, boolean> = { attention: true, machines: !!d.machines?.length, production: !!d.o, quality: !!d.q, orders: !!d.o, stock: !!d.alerts };
  const ms = machineSummary(d.machines);
  const blocks: Record<Section, React.ReactNode> = {
    attention: <Block title="À traiter d’abord"><AttentionList items={att} /></Block>,
    machines: <Block title="Atelier en direct" aside={`${ms.running}/${ms.total} en marche`}><MachineList machines={d.machines ?? []} /></Block>,
    production: <Block title="Fabrication" aside={d.p ? `${Number(d.p.IN_PROGRESS ?? 0)} en cours · ${Number(d.p.RELEASED ?? 0)} lancés` : undefined}>{d.o ? <Flow stats={d.o} /> : null}</Block>,
    orders: <Block title="Commandes">{d.o ? <Flow stats={d.o} /> : null}</Block>,
    quality: <Block title="Qualité">{d.q ? <QualityRing q={d.q} pareto={d.pareto ?? []} /> : null}</Block>,
    stock: <Block title="Stock à réapprovisionner" aside={d.alerts ? `${d.alerts.length} article(s)` : undefined}><StockList alerts={d.alerts ?? []} /></Block>,
  };
  // production and orders show the same flow: keep only the first of the two in the role's plan (sales: Commandes, others: Fabrication)
  const shown = plan.filter(s => has[s]).filter((s, i, a) => !((s === 'orders' || s === 'production') && a.findIndex(x => x === 'orders' || x === 'production') !== i));
  return <Screen onRefresh={load} refreshing={ref}>
    <Reveal>{head}<Text style={{ color: t.text2, fontSize: 15, marginTop: 8, lineHeight: 21 }}>{headline(att)}</Text></Reveal>
    {shown.length === 0 ? <Empty text="Aucun indicateur n'est accessible avec votre rôle." /> : shown.map((s, i) => <Reveal key={s} order={i + 1}>{blocks[s]}</Reveal>)}
  </Screen>;
}
