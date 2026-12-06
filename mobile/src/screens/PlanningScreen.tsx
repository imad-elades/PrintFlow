import React, { useMemo, useState } from 'react';
import { View } from 'react-native';
import { Screen, H1, Sub, Card, P, Button, Field, ErrorBox, Loading, Empty, Badge } from '../ui';
import { post, errorText } from '../api';
import { useTheme } from '../theme';
import { useList } from '../hooks';
import { parseWhen } from '../planningUtil';

/** Team planning: events for the next 14 days, "my events", import of production orders (leads), quick event creation. */
export function PlanningScreen() {
  const t = useTheme(); const [mine, setMine] = useState(false); const range = useMemo(() => ({ from: Date.now() - 86400000, to: Date.now() + 14 * 86400000 }), []);
  const { rows, err, ref, load, setErr } = useList(mine ? '/api/comm/planning/mine' : '/api/comm/planning', mine ? undefined : range);
  const [title, setTitle] = useState(''); const [start, setStart] = useState(''); const [dur, setDur] = useState('60'); const [place, setPlace] = useState('');
  const run = async (f: () => Promise<any>) => { try { await f(); setErr(''); await load(); } catch (e) { setErr(errorText(e)); } };
  const when = parseWhen(start); const ok = title.trim() && when !== null;
  return <Screen onRefresh={load} refreshing={ref}><H1>Planning</H1><Sub>Réunions, interventions et ordres de fabrication.</Sub><ErrorBox text={err} />
    <View style={{ flexDirection: 'row', gap: 8 }}><View style={{ flex: 1 }}><Button label={mine ? 'Tous les événements' : 'Mes événements'} kind="ghost" onPress={() => setMine(!mine)} /></View>
      <View style={{ flex: 1 }}><Button label="Importer les OF" kind="ghost" onPress={() => run(() => post('/api/comm/planning/sync-production'))} /></View></View>
    {rows === null && !err ? <Loading /> : rows?.length === 0 ? <Empty text="Rien de planifié." /> : rows?.map(e => <Card key={e.id}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><P bold>{e.title}</P><Badge label={e.kind} /></View>
      <P small color={t.text2}>{new Date(e.startAt).toLocaleString('fr-FR', { weekday: 'short', day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' })} → {new Date(e.endAt).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' })}{e.location ? ` · ${e.location}` : ''}</P>
      {e.attendees?.length ? <P small color={t.text2}>{e.attendees.join(', ')}</P> : null}</Card>)}
    <Card><P bold>Nouvel événement</P><Field label="Titre" value={title} onChangeText={setTitle} /><Field label="Début (AAAA-MM-JJ HH:MM)" value={start} onChangeText={setStart} placeholder="2026-12-08 09:00" autoCapitalize="none" />
      <Field label="Durée (minutes)" value={dur} onChangeText={setDur} keyboardType="number-pad" /><Field label="Lieu" value={place} onChangeText={setPlace} />
      <Button label="Planifier" disabled={!ok} onPress={() => run(async () => { await post('/api/comm/planning', { title: title.trim(), kind: 'MEETING', startAt: when!, endAt: when! + Math.max(5, Number(dur) || 60) * 60000, location: place || undefined, attendees: [] }); setTitle(''); setStart(''); setPlace(''); })} /></Card></Screen>;
}
