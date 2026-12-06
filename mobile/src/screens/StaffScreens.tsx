import React, { useCallback, useEffect, useState } from 'react';
import { RefreshControl, ScrollView, View } from 'react-native';
import { Screen, H1, Sub, Card, P, Button, Field, ErrorBox, Loading, Empty, Badge, Kpi, Grid, Bars, Segmented } from '../ui';
import { get, post, page, errorText } from '../api';
import { useAuth } from '../auth';
import { ORDER_LABEL, MACHINE_LABEL, TASK_LABEL, money, hasAny } from '../domain';
import { useTheme } from '../theme';
import { downloadAndShare } from '../files';

const safe = async <T,>(p: Promise<T>): Promise<T | null> => { try { return await p; } catch { return null; } };
const PAY_LABEL: Record<string, string> = { SUCCEEDED: 'Payé', FAILED: 'Échoué', REQUIRES_PAYMENT: 'À encaisser', PENDING: 'En attente', REFUNDED: 'Remboursé', TEST_CARD: 'Carte test', COD: 'À la livraison', BANK_TRANSFER: 'Virement', PAYPAL: 'PayPal', CMI: 'CMI', YOUCANPAY: 'YouCan Pay' };
const pct = (v: any) => (Number(v) * 100).toFixed(1).replace('.', ',') + ' %';

export function DashboardScreen() {
  const { roles, username } = useAuth(); const t = useTheme();
  const [d, setD] = useState<any>(null); const [ref, setRef] = useState(false);
  const load = useCallback(async () => {
    setRef(true);
    const [o, p, q, l, a, pa] = await Promise.all([safe(get('/api/orders/stats')), safe(get('/api/production-orders/stats')), safe(get('/api/quality/kpis')), safe(get('/api/production-orders/late')), safe(get('/api/stock-alerts')), safe(get('/api/quality/pareto'))]);
    setD({ o, p, q, l: page(l), a: page(a), pa: Array.isArray(pa) ? pa : [] }); setRef(false);
  }, []);
  useEffect(() => { load(); }, [load]);
  if (!d) return <Screen><H1>Accueil</H1><Loading /></Screen>;
  const total = d.o ? Object.values(d.o).reduce((a: number, b: any) => a + Number(b), 0) : null;
  return <Screen onRefresh={load} refreshing={ref}><H1>Bonjour {username}</H1><Sub>Vue d'ensemble de l'atelier. Tirez pour actualiser.</Sub>
    <Grid>
      {d.o && <Kpi label="Commandes" value={total as number} />}
      {d.p && <Kpi label="Fabrication en cours" value={Number(d.p.IN_PROGRESS ?? 0) + Number(d.p.RELEASED ?? 0)} />}
      {d.p && <Kpi label="OF en retard" value={d.p.late ?? 0} tone={Number(d.p.late ?? 0) > 0 ? 'bad' : 'ok'} />}
      {d.a && <Kpi label="Alertes stock" value={d.a.length} tone={d.a.length > 0 ? 'warn' : 'ok'} />}
      {d.q && <Kpi label="Conformité" value={pct(d.q.conformityRate)} tone="ok" />}
      {d.q && <Kpi label="Taux de rebut" value={pct(d.q.rejectRate)} tone={Number(d.q.rejectRate) > 0.05 ? 'bad' : undefined} />}
    </Grid>
    {d.o && <Card><P bold>Commandes par statut</P><View style={{ height: 8 }} /><Bars data={Object.entries(d.o).map(([k, v]) => ({ label: ORDER_LABEL[k] ?? k, value: Number(v) }))} /></Card>}
    {d.pa.length > 0 && <Card><P bold>Pareto des défauts</P><View style={{ height: 8 }} /><Bars data={d.pa.map((x: any) => ({ label: x.type, value: Number(x.quantity) }))} /></Card>}
    {d.l.length > 0 && <Card><P bold>Production en retard</P>{d.l.map((x: any) => <P key={x.id} small color={t.bad}>{x.reference} · échéance {x.dueDate}</P>)}</Card>}
    {!d.o && !d.p && !d.q && !d.a && <Empty text="Aucun indicateur n'est accessible avec votre rôle." />}
    <P small color={t.text2}>Rôles : {roles.join(', ')}</P></Screen>;
}

export function StaffOrdersScreen() {
  const [rows, setRows] = useState<any[] | null>(null); const [err, setErr] = useState(''); const [ref, setRef] = useState(false); const [q, setQ] = useState(''); const [open, setOpen] = useState<string | null>(null); const t = useTheme();
  const load = useCallback(async () => { setRef(true); try { setRows(page(await get('/api/orders', { size: 100 }))); setErr(''); } catch (e) { setErr(errorText(e)); } finally { setRef(false); } }, []);
  useEffect(() => { load(); }, [load]);
  const { getToken, roles } = useAuth();
  const pdf = async (o: any, kind: 'order-slip' | 'delivery-note') => { try { const tk = await getToken(); if (!tk) throw new Error('x'); await downloadAndShare(`/api/documents/orders/${o.id}/${kind}.pdf`, `${kind === 'order-slip' ? 'bon-commande' : 'bon-livraison'}-${o.orderNumber}.pdf`, tk); } catch (e: any) { setErr(e?.status ? errorText(e) : 'Téléchargement impossible.'); } };
  const act = async (o: any, a: string) => { try { await post(`/api/orders/${o.id}/${a}`); await load(); } catch (e) { setErr(errorText(e)); } };
  const transition = async (o: any, to: string) => { try { await post(`/api/orders/${o.id}/transition`, { toStatus: to, comment: null }); await load(); } catch (e) { setErr(errorText(e)); } };
  const list = (rows ?? []).filter(o => !q || String(o.orderNumber).toLowerCase().includes(q.toLowerCase()));
  return <Screen onRefresh={load} refreshing={ref}><H1>Commandes</H1><Sub>{rows ? `${rows.length} commande(s)` : 'Chargement…'}</Sub><Field label="Rechercher un numéro" value={q} onChangeText={setQ} autoCapitalize="none" /><ErrorBox text={err} />
    {rows === null && !err ? <Loading /> : list.length === 0 ? <Empty text="Aucune commande." /> : list.map(o => <Card key={o.id} onPress={() => setOpen(open === o.id ? null : o.id)}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><P bold>{o.orderNumber}</P><P bold>{money(o.totalAmount)}</P></View>
      <View style={{ flexDirection: 'row', gap: 8, marginTop: 4 }}><Badge label={ORDER_LABEL[o.status] ?? o.status} tone={o.status === 'CANCELLED' ? 'bad' : o.status === 'DELIVERED' ? 'ok' : 'accent'} /><P small color={t.text2}>{String(o.createdAt ?? '').slice(0, 10)}</P></View>
      {open === o.id && <View style={{ marginTop: 8 }}>{hasAny(roles, 'ADMIN', 'MANAGER', 'SALES') && <><Button label="Bon de commande (PDF)" kind="ghost" onPress={() => pdf(o, 'order-slip')} /><Button label="Bon de livraison (PDF)" kind="ghost" onPress={() => pdf(o, 'delivery-note')} /></>}{o.status === 'DRAFT' && <Button label="Confirmer" onPress={() => act(o, 'confirm')} />}{o.status !== 'CANCELLED' && o.status !== 'DELIVERED' && <Button label="Annuler" kind="danger" onPress={() => transition(o, 'CANCELLED')} />}</View>}</Card>)}</Screen>;
}

export function PaymentsStaffScreen() {
  const [rows, setRows] = useState<any[] | null>(null); const [err, setErr] = useState(''); const [ref, setRef] = useState(false);
  const load = useCallback(async () => { setRef(true); try { setRows(await get('/api/payments')); setErr(''); } catch (e) { setErr(errorText(e)); } finally { setRef(false); } }, []);
  useEffect(() => { load(); }, [load]);
  const { getToken, roles } = useAuth();
  const pdf = async (o: any, kind: 'order-slip' | 'delivery-note') => { try { const tk = await getToken(); if (!tk) throw new Error('x'); await downloadAndShare(`/api/documents/orders/${o.id}/${kind}.pdf`, `${kind === 'order-slip' ? 'bon-commande' : 'bon-livraison'}-${o.orderNumber}.pdf`, tk); } catch (e: any) { setErr(e?.status ? errorText(e) : 'Téléchargement impossible.'); } };
  const act = async (p: any, what: string) => { try { await post(`/api/payments/${p.id}/${what}`, what === 'reject-transfer' ? {} : undefined as any); await load(); } catch (e) { setErr(errorText(e)); } };
  return <Screen onRefresh={load} refreshing={ref}><H1>Paiements</H1><Sub>Encaissements à valider (livraison, virement).</Sub><ErrorBox text={err} />
    {rows === null && !err ? <Loading /> : rows?.length === 0 ? <Empty text="Aucun paiement." /> : rows?.map(p => <Card key={p.id}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><P bold>{p.orderNumber}</P><P bold>{money(p.amount)}</P></View>
      <View style={{ flexDirection: 'row', gap: 8, marginTop: 4 }}><Badge label={PAY_LABEL[p.method] ?? p.method} /><Badge label={PAY_LABEL[p.status] ?? p.status} tone={p.status === 'SUCCEEDED' ? 'ok' : p.status === 'FAILED' ? 'bad' : 'warn'} /></View>
      {p.status === 'REQUIRES_PAYMENT' && (p.method === 'COD' || p.method === 'BANK_TRANSFER') && <View style={{ marginTop: 6 }}><Button label={p.method === 'COD' ? 'Espèces encaissées' : 'Virement reçu'} onPress={() => act(p, p.method === 'COD' ? 'collect' : 'validate-transfer')} />{p.method === 'BANK_TRANSFER' && <Button label="Rejeter" kind="danger" onPress={() => act(p, 'reject-transfer')} />}</View>}</Card>)}</Screen>;
}

type Tab = 'tasks' | 'machines' | 'stocks';
export function WorkshopScreen() {
  const { roles } = useAuth();
  const tabs = ([['tasks', 'Tâches', ['OPERATOR', 'PRODUCTION_MANAGER', 'ADMIN']], ['machines', 'Machines', ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'OPERATOR', 'QUALITY', 'MAINTENANCE']], ['stocks', 'Stocks', ['ADMIN', 'MANAGER', 'PRODUCTION_MANAGER', 'WAREHOUSE', 'QUALITY']]] as [Tab, string, string[]][]).filter(x => hasAny(roles, ...x[2]));
  const [tab, setTab] = useState<Tab>(tabs[0]?.[0] ?? 'machines');
  return <Screen scroll={false}><View style={{ paddingHorizontal: 16, paddingTop: 16 }}><H1>Atelier</H1>{tabs.length > 1 && <Segmented items={tabs.map(x => ({ key: x[0], label: x[1] }))} value={tab} onChange={setTab} />}</View>
    <View style={{ flex: 1 }}>{tab === 'tasks' ? <Tasks /> : tab === 'machines' ? <Machines /> : <Stocks />}</View></Screen>;
}
function Body({ children, onRefresh, refreshing }: any) { const t = useTheme(); return <ScrollView contentContainerStyle={{ padding: 16, paddingTop: 0, paddingBottom: 32 }} refreshControl={<RefreshControl refreshing={refreshing} onRefresh={onRefresh} tintColor={t.accent} />}>{children}</ScrollView>; }

function useList(url: string, query?: any) {
  const [rows, setRows] = useState<any[] | null>(null); const [err, setErr] = useState(''); const [ref, setRef] = useState(false);
  const load = useCallback(async () => { setRef(true); try { setRows(page(await get(url, query))); setErr(''); } catch (e) { setErr(errorText(e)); } finally { setRef(false); } }, [url]);
  useEffect(() => { load(); }, [load]);
  const { getToken, roles } = useAuth();
  const pdf = async (o: any, kind: 'order-slip' | 'delivery-note') => { try { const tk = await getToken(); if (!tk) throw new Error('x'); await downloadAndShare(`/api/documents/orders/${o.id}/${kind}.pdf`, `${kind === 'order-slip' ? 'bon-commande' : 'bon-livraison'}-${o.orderNumber}.pdf`, tk); } catch (e: any) { setErr(e?.status ? errorText(e) : 'Téléchargement impossible.'); } }; return { rows, err, ref, load, setErr };
}
function Tasks() {
  const { rows, err, ref, load, setErr } = useList('/api/production-operations/mine'); const t = useTheme(); const [done, setDone] = useState<Record<string, string>>({}); const [inc, setInc] = useState<Record<string, string>>({});
  const run = async (f: () => Promise<any>) => { try { await f(); await load(); setErr(''); } catch (e) { setErr(errorText(e)); } };
  return <Body onRefresh={load} refreshing={ref}><ErrorBox text={err} />{rows === null && !err ? <Loading /> : rows?.length === 0 ? <Empty text="Aucune tâche affectée." /> : rows?.map(x => <Card key={x.id}>
    <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><P bold>{x.sequence}. {x.name}</P><Badge label={TASK_LABEL[x.status] ?? x.status} tone={x.status === 'IN_PROGRESS' ? 'accent' : 'neutral'} /></View>
    <P small color={t.text2}>{x.completedQuantity}/{x.plannedQuantity} pièces</P>
    <Button label="Démarrer" kind="ghost" onPress={() => run(() => post(`/api/production-operations/${x.id}/start`, undefined as any))} />
    <Field label="Quantité terminée" value={done[x.id] ?? ''} onChangeText={v => setDone({ ...done, [x.id]: v })} keyboardType="number-pad" placeholder={String(x.plannedQuantity)} />
    <Button label="Terminer" onPress={() => { const n = Number(done[x.id] || x.plannedQuantity); run(() => post(`/api/production-operations/${x.id}/complete`, { completedQuantity: n, goodQuantity: n, rejectedQuantity: 0 })); }} />
    <View style={{ height: 8 }} /><Field label="Signaler un incident" value={inc[x.id] ?? ''} onChangeText={v => setInc({ ...inc, [x.id]: v })} placeholder="Décrivez le problème" />
    <Button label="Signaler" kind="danger" disabled={!inc[x.id]} onPress={() => run(() => post('/api/incidents', { operationId: x.id, productionOrderId: x.productionOrderId, severity: 'MEDIUM', description: inc[x.id] }))} /></Card>)}</Body>;
}
function Machines() {
  // Live view: polls the digital-twin state every 4 s (machines + latest sensors + KPIs), same API as the web Atelier live.
  const [tw, setTw] = useState<any>(null); const [err, setErr] = useState(''); const [ref, setRef] = useState(false); const [at, setAt] = useState('');
  const t = useTheme();
  const load = useCallback(async () => { try { setTw(await get('/api/twin/state')); setErr(''); setAt(new Date().toLocaleTimeString('fr-FR')); } catch (e) { setErr(errorText(e)); } finally { setRef(false); } }, []);
  useEffect(() => { load(); const id = setInterval(load, 4000); return () => clearInterval(id); }, [load]);
  const k = tw?.kpi;
  return <Body onRefresh={() => { setRef(true); load(); }} refreshing={ref}><ErrorBox text={err} />
    {tw === null && !err ? <Loading /> : <>
      <P small color={t.text2}>En direct{at ? ' · mis à jour à ' + at : ''}</P>
      {k && <Grid><Kpi label="En marche" value={`${k.running}/${k.machines}`} tone={k.running === k.machines ? 'ok' : 'warn'} /><Kpi label="Alarmes" value={k.alarms} tone={k.alarms ? 'bad' : 'ok'} /><Kpi label="Puissance kW" value={k.powerKw} /><Kpi label="Pièces/h" value={k.unitsPerHour} /></Grid>}
      {tw?.machines?.length === 0 ? <Empty text="Aucune machine." /> : tw?.machines?.map((m: any) => <Card key={m.id}>
        <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><P bold>{m.name}</P><Badge label={m.stale ? 'Hors ligne' : (MACHINE_LABEL[m.status] ?? m.status)} tone={m.stale ? 'neutral' : m.status === 'RUNNING' ? 'ok' : m.status === 'ERROR' || m.status === 'STOPPED' ? 'bad' : 'neutral'} /></View>
        <P small>{m.code}{m.type ? ' · ' + m.type : ''}</P>
        <P>{m.temperature ?? '–'} °C · compteur {m.counter ?? '–'} · santé {m.health ?? '–'}%</P>
        {m.metrics && <P small color={t.text2}>{[m.metrics.powerKw != null && `${m.metrics.powerKw} kW`, m.metrics.vibrationMms != null && `vibration ${m.metrics.vibrationMms} mm/s`, m.metrics.inkW != null && `encre blanche ${m.metrics.inkW}%`, m.metrics.pressureBar != null && `${m.metrics.pressureBar} bar`].filter(Boolean).join(' · ')}</P>}
        {m.lastSignalAt && <P small color={t.text2}>Dernier signal : {String(m.lastSignalAt).slice(0, 19).replace('T', ' ')}</P>}</Card>)}</>}</Body>;
}
function Stocks() {
  const { rows, err, ref, load } = useList('/api/stocks', { size: 200 }); const t = useTheme();
  return <Body onRefresh={load} refreshing={ref}><ErrorBox text={err} />{rows === null && !err ? <Loading /> : rows?.length === 0 ? <Empty text="Aucun article." /> : rows?.map(s => <Card key={s.sku ?? s.materialId}>
    <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><P bold>{s.name}</P>{s.low && <Badge label="Stock bas" tone="bad" />}</View>
    <P small>{s.sku} · disponible {s.available ?? s.onHand} {s.unit} (seuil {s.minThreshold})</P>
    <View style={{ height: 6, backgroundColor: t.surface2, borderRadius: 3, marginTop: 6 }}><View style={{ height: 6, borderRadius: 3, width: `${Math.max(4, Math.min(100, (Number(s.available ?? s.onHand) / (Number(s.minThreshold) || 1)) * 50))}%`, backgroundColor: s.low ? t.bad : t.ok }} /></View></Card>)}</Body>;
}
