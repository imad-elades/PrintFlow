import React, { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { Platform, View } from 'react-native';
import * as Notifications from 'expo-notifications';
import { useAuth } from './auth';
import { get, post, errorText } from './api';
import { Screen, H1, Sub, Card, P, Button, Badge, ErrorBox, Loading, Empty, Segmented } from './ui';
import { useTheme } from './theme';

/** Notification counters for the signed-in user (server is role-scoped: the user only receives what their roles allow). Polling, not push. */
interface Ctx { unread: number; messages: number; refresh(): Promise<void>; }
const NCtx = createContext<Ctx>({ unread: 0, messages: 0, refresh: async () => {} });
export const useCounters = () => useContext(NCtx);

if (Platform.OS !== 'web') Notifications.setNotificationHandler({ handleNotification: async () => ({ shouldShowAlert: true, shouldPlaySound: false, shouldSetBadge: false }) });

export function NotificationsProvider({ children, staff }: { children: React.ReactNode; staff: boolean }) {
  const { token } = useAuth(); const [unread, setUnread] = useState(0); const [messages, setMessages] = useState(0); const last = useRef(-1);
  const refresh = useCallback(async () => {
    try {
      const n = await get('/api/notifications/unread-count'); const u = Number(n?.unread ?? 0); setUnread(u);
      if (last.current >= 0 && u > last.current && Platform.OS !== 'web') {
        try { await Notifications.scheduleNotificationAsync({ content: { title: 'PrintFlow', body: `${u - last.current} nouvelle(s) notification(s)` }, trigger: null }); } catch { /* permission refused: counters still work */ }
      }
      last.current = u;
    } catch { /* offline or no access: keep the previous counter */ }
    if (staff) { try { const m = await get('/api/comm/channels/unread-total'); setMessages(Number(m?.unread ?? m?.total ?? 0)); } catch { /* ignore */ } }
  }, [staff]);
  useEffect(() => {
    if (!token) { setUnread(0); setMessages(0); last.current = -1; return; }
    if (Platform.OS !== 'web') Notifications.requestPermissionsAsync().catch(() => {});
    refresh(); const id = setInterval(refresh, 15000); return () => clearInterval(id);
  }, [token, refresh]);
  const v = useMemo(() => ({ unread, messages, refresh }), [unread, messages, refresh]);
  return <NCtx.Provider value={v}>{children}</NCtx.Provider>;
}

const SEV: Record<string, 'bad' | 'warn' | 'accent'> = { CRITICAL: 'bad', WARNING: 'warn', INFO: 'accent' };
const TYPE_LABEL: Record<string, string> = { STOCK_LOW: 'Stock bas', QUALITY_FAILED: 'Qualité', MACHINE_ALARM: 'Machine', MESSAGE: 'Message', GROUP_ADDED: 'Groupe', TASK_ASSIGNED: 'Tâche', TASK_DONE: 'Tâche terminée' };

export function NotificationsScreen() {
  const t = useTheme(); const c = useCounters();
  const [mode, setMode] = useState<'all' | 'unread'>('all'); const [items, setItems] = useState<any[] | null>(null); const [err, setErr] = useState(''); const [ref, setRef] = useState(false);
  const load = useCallback(async () => { setRef(true); try { const r = await get('/api/notifications', { limit: 50, unread: mode === 'unread' }); setItems(r.items ?? []); setErr(''); c.refresh(); } catch (e) { setErr(errorText(e)); } finally { setRef(false); } }, [mode]);
  useEffect(() => { load(); }, [load]);
  const read = async (n: any) => { if (n.read) return; try { await post(`/api/notifications/${n.id}/read`); await load(); } catch (e) { setErr(errorText(e)); } };
  const readAll = async () => { try { await post('/api/notifications/read-all'); await load(); } catch (e) { setErr(errorText(e)); } };
  return <Screen onRefresh={load} refreshing={ref}><H1>Alertes</H1><Sub>{c.unread} non lue(s). Vous ne voyez que les alertes de votre rôle.</Sub>
    <Segmented items={[{ key: 'all', label: 'Toutes' }, { key: 'unread', label: 'Non lues' }]} value={mode} onChange={setMode} />
    <ErrorBox text={err} />{c.unread > 0 && <Button label="Tout marquer comme lu" kind="ghost" onPress={readAll} />}
    {items === null && !err ? <Loading /> : items?.length === 0 ? <Empty text="Aucune notification." /> : items?.map(n => <Card key={n.id} onPress={() => read(n)} style={n.read ? undefined : { borderColor: t.accent }}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' }}><Badge label={TYPE_LABEL[n.type] ?? n.type} tone={SEV[n.severity] ?? 'neutral'} />{!n.read && <Badge label="Nouveau" tone="accent" />}</View>
      <P bold style={{ marginTop: 6 }}>{n.title}</P>{n.body ? <P small color={t.text2}>{n.body}</P> : null}
      <P small color={t.text2} style={{ marginTop: 4 }}>{new Date(n.createdAt).toLocaleString('fr-FR')}</P></Card>)}</Screen>;
}
