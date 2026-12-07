import React, { useCallback, useEffect, useState } from 'react';
import { View } from 'react-native';
import { Screen, H1, Sub, Card, P, Badge, Loading, Empty, ErrorBox, Kpi, Grid, Field } from '../ui';
import { API_URL } from '../config';
import { get, ApiError } from '../api';
import { errorText } from '../api';
import { useTheme } from '../theme';
import { PROBES, probeState } from '../adminUtil';

async function probe(p: { path: string; q?: Record<string, any> }): Promise<number> {
  try { await get(p.path, p.q); return 200; } catch (e) { return e instanceof ApiError ? e.status : 0; }
}

/** ADMIN, read only: user accounts with their realm roles, and service availability. No write action here (create/disable stay on the web console). */
export function AdminScreen() {
  const t = useTheme();
  const [users, setUsers] = useState<any[] | null>(null); const [err, setErr] = useState(''); const [q, setQ] = useState('');
  const [gw, setGw] = useState<string>('…'); const [svc, setSvc] = useState<{ label: string; s: 'UP' | 'DOWN' }[] | null>(null); const [ref, setRef] = useState(false);
  const load = useCallback(async () => {
    setRef(true);
    try { setUsers(await get('/api/admin/users', { search: q })); setErr(''); } catch (e) { setErr(errorText(e)); }
    try { const r = await fetch(API_URL + '/actuator/health'); const j = await r.json().catch(() => null); setGw(j?.status ?? (r.ok ? 'UP' : 'DOWN')); } catch { setGw('DOWN'); }
    setSvc(await Promise.all(PROBES.map(async p => ({ label: p.label, s: probeState(await probe(p)) }))));
    setRef(false);
  }, [q]);
  useEffect(() => { load(); }, [load]);
  const up = svc?.filter(x => x.s === 'UP').length ?? 0;
  return <Screen onRefresh={load} refreshing={ref}><H1>Administration</H1><Sub>Lecture seule : utilisateurs, rôles et état des services.</Sub>
    <Grid><Kpi label="Passerelle" value={gw} tone={gw === 'UP' ? 'ok' : 'bad'} /><Kpi label="Services joignables" value={svc ? `${up}/${svc.length}` : '…'} tone={svc && up === svc.length ? 'ok' : 'warn'} /><Kpi label="Utilisateurs" value={users?.length ?? '…'} /></Grid>
    <P bold>État des services</P>
    <Card>{svc === null ? <Loading /> : svc.map(x => <View key={x.label} style={{ flexDirection: 'row', justifyContent: 'space-between', paddingVertical: 4 }}><P>{x.label}</P><Badge label={x.s === 'UP' ? 'Joignable' : 'Indisponible'} tone={x.s === 'UP' ? 'ok' : 'bad'} /></View>)}
      <P small color={t.text2}>Joignable = le service répond (même 401/403). Ce n'est pas une sonde de santé interne.</P></Card>
    <P bold>Utilisateurs et rôles</P>
    <Field label="Rechercher" value={q} onChangeText={setQ} autoCapitalize="none" />
    <ErrorBox text={err} />
    {users === null && !err ? <Loading /> : users?.length === 0 ? <Empty text="Aucun utilisateur." /> : users?.map(u => <Card key={u.id}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><P bold>{u.username}</P><Badge label={u.enabled ? 'Actif' : 'Désactivé'} tone={u.enabled ? 'ok' : 'warn'} /></View>
      <P small color={t.text2}>{[u.firstName, u.lastName].filter(Boolean).join(' ')}{u.email ? ' · ' + u.email : ''}</P>
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginTop: 6 }}>{(u.roles ?? []).map((r: string) => <Badge key={r} label={r} tone="accent" />)}</View></Card>)}
  </Screen>;
}
