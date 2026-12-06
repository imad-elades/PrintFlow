import React, { useCallback, useEffect, useState } from 'react';
import { Pressable, View } from 'react-native';
import { Screen, H1, Sub, Card, P, Button, Field, ErrorBox, Loading, Empty, Badge, Kpi, Grid, Segmented } from '../ui';
import { get, post, errorText } from '../api';
import { useTheme } from '../theme';
import { useList } from '../hooks';

const COLS = [['TODO', 'À faire'], ['DOING', 'En cours'], ['REVIEW', 'À valider'], ['DONE', 'Terminé']] as const;
const PRIO: Record<string, 'bad' | 'warn' | 'accent' | 'neutral'> = { URGENT: 'bad', HIGH: 'warn', MEDIUM: 'accent', LOW: 'neutral' };
type St = typeof COLS[number][0];

/** Agile board: boards, sprints, tasks by status, move/assign. Rules (who may create sprints, etc.) are enforced by communication-service. */
export function AgileScreen() {
  const t = useTheme(); const boards = useList('/api/comm/agile/boards'); const [bid, setBid] = useState<string>(''); const [col, setCol] = useState<St>('TODO');
  const [tasks, setTasks] = useState<any[] | null>(null); const [stats, setStats] = useState<any>(null); const [err, setErr] = useState(''); const [ref, setRef] = useState(false);
  const [title, setTitle] = useState(''); const [assignee, setAssignee] = useState(''); const [prio, setPrio] = useState('MEDIUM'); const dir = useList('/api/comm/directory');
  useEffect(() => { if (!bid && boards.rows?.length) setBid(boards.rows[0].id); }, [boards.rows, bid]);
  const load = useCallback(async () => {
    if (!bid) return; setRef(true);
    try { const [x, s] = await Promise.all([get(`/api/comm/agile/boards/${bid}/tasks`), get('/api/comm/agile/stats')]); setTasks(Array.isArray(x) ? x : []); setStats(s); setErr(''); } catch (e) { setErr(errorText(e)); } finally { setRef(false); }
  }, [bid]);
  useEffect(() => { load(); }, [load]);
  const run = async (f: () => Promise<any>) => { try { await f(); await load(); } catch (e) { setErr(errorText(e)); } };
  const list = (tasks ?? []).filter(x => x.status === col);
  return <Screen onRefresh={load} refreshing={ref}><H1>Agile</H1><Sub>Tableau des tâches de l'équipe.</Sub>
    {boards.rows && boards.rows.length > 1 && <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginBottom: 10 }}>{boards.rows.map(b => <Pressable key={b.id} onPress={() => setBid(b.id)}><Badge label={b.name} tone={b.id === bid ? 'accent' : 'neutral'} /></Pressable>)}</View>}
    {stats && <Grid><Kpi label="Mes tâches" value={stats.mine ?? 0} /><Kpi label="En retard" value={stats.overdue ?? 0} tone={Number(stats.overdue) > 0 ? 'bad' : 'ok'} /></Grid>}
    <ErrorBox text={err || boards.err} />
    <Segmented items={COLS.map(([k, l]) => ({ key: k, label: `${l} ${(tasks ?? []).filter(x => x.status === k).length}` }))} value={col} onChange={setCol} />
    {tasks === null && !err ? <Loading /> : list.length === 0 ? <Empty text="Aucune tâche dans cette colonne." /> : list.map(x => <Card key={x.id}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><P bold>{x.title}</P><Badge label={x.priority} tone={PRIO[x.priority] ?? 'neutral'} /></View>
      <P small color={t.text2}>{x.assignee || 'Non assignée'}{x.points != null ? ` · ${x.points} pt` : ''}{x.dueDate ? ` · échéance ${x.dueDate}` : ''}{x.refLabel ? ` · ${x.refLabel}` : ''}</P>
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 6 }}>{COLS.filter(([k]) => k !== x.status).map(([k, l]) => <Pressable key={k} onPress={() => run(() => post(`/api/comm/agile/tasks/${x.id}/move`, { status: k }))}><Badge label={`→ ${l}`} /></Pressable>)}</View></Card>)}
    <Card><P bold>Nouvelle tâche</P><Field label="Titre" value={title} onChangeText={setTitle} />
      <P small color={t.text2}>Assignée à</P><View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginVertical: 6 }}>{(dir.rows ?? []).map(u => <Pressable key={u.username} onPress={() => setAssignee(assignee === u.username ? '' : u.username)}><Badge label={u.username} tone={assignee === u.username ? 'accent' : 'neutral'} /></Pressable>)}</View>
      <View style={{ flexDirection: 'row', gap: 6, marginVertical: 6 }}>{['LOW', 'MEDIUM', 'HIGH', 'URGENT'].map(p => <Pressable key={p} onPress={() => setPrio(p)}><Badge label={p} tone={prio === p ? PRIO[p] : 'neutral'} /></Pressable>)}</View>
      <Button label="Ajouter" disabled={!title.trim() || !bid} onPress={() => run(async () => { await post(`/api/comm/agile/boards/${bid}/tasks`, { title: title.trim(), priority: prio, assignee: assignee || undefined, points: 1 }); setTitle(''); })} /></Card></Screen>;
}
