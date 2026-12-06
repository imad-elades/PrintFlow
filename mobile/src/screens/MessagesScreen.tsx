import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Pressable, ScrollView, View } from 'react-native';
import { Screen, H1, Sub, Card, P, Button, Field, ErrorBox, Loading, Empty, Badge } from '../ui';
import { get, post, errorText } from '../api';
import { useAuth } from '../auth';
import { useTheme } from '../theme';
import { useList } from '../hooks';
import { useCounters } from '../notifications';

/** Internal messaging: channels, groups, direct messages. Server enforces membership; a non-member gets 404/403. */
export function MessagesScreen() {
  const t = useTheme(); const c = useCounters(); const { rows, err, ref, load, setErr } = useList('/api/comm/channels', undefined, 10000);
  const [open, setOpen] = useState<any>(null); const [mode, setMode] = useState<'' | 'group' | 'dm'>(''); const [name, setName] = useState(''); const [who, setWho] = useState('');
  const dir = useList('/api/comm/directory');
  if (open) return <Chat channel={open} onBack={() => { setOpen(null); load(); c.refresh(); }} />;
  const toggle = (u: string) => setWho(w => { const s = new Set(w.split(',').filter(Boolean)); s.has(u) ? s.delete(u) : s.add(u); return [...s].join(','); });
  const create = async () => {
    try {
      if (mode === 'group') { const ch = await post('/api/comm/channels', { name, topic: '', members: who.split(',').filter(Boolean) }); setOpen(ch); }
      else { const ch = await post('/api/comm/channels/direct', { username: who.split(',')[0] }); setOpen({ ...ch, name: who.split(',')[0] }); }
      setMode(''); setName(''); setWho(''); load();
    } catch (e) { setErr(errorText(e)); }
  };
  return <Screen onRefresh={load} refreshing={ref}><H1>Messages</H1><Sub>Canaux, groupes et messages directs de l'équipe.</Sub><ErrorBox text={err} />
    <View style={{ flexDirection: 'row', gap: 8 }}><View style={{ flex: 1 }}><Button label="+ Groupe" kind="ghost" onPress={() => setMode(mode === 'group' ? '' : 'group')} /></View><View style={{ flex: 1 }}><Button label="+ Message direct" kind="ghost" onPress={() => setMode(mode === 'dm' ? '' : 'dm')} /></View></View>
    {mode !== '' && <Card>{mode === 'group' && <Field label="Nom du groupe" value={name} onChangeText={setName} />}
      <P small color={t.text2}>{mode === 'group' ? 'Membres' : 'Destinataire'}</P>
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginVertical: 8 }}>{(dir.rows ?? []).map(u => <Pressable key={u.username} onPress={() => (mode === 'group' ? toggle(u.username) : setWho(u.username))}>
        <Badge label={u.username} tone={who.split(',').includes(u.username) ? 'accent' : 'neutral'} /></Pressable>)}</View>
      <Button label={mode === 'group' ? 'Créer le groupe' : 'Ouvrir la conversation'} disabled={!who || (mode === 'group' && !name.trim())} onPress={create} /></Card>}
    {rows === null && !err ? <Loading /> : rows?.length === 0 ? <Empty text="Aucune conversation." /> : rows?.map(ch => <Card key={ch.id} onPress={() => setOpen(ch)}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><P bold>{ch.kind === 'DIRECT' ? '@ ' : '# '}{ch.name}</P>{Number(ch.unread) > 0 && <Badge label={String(ch.unread)} tone="accent" />}</View>
      {ch.topic ? <P small color={t.text2}>{ch.topic}</P> : null}</Card>)}</Screen>;
}

function Chat({ channel, onBack }: { channel: any; onBack: () => void }) {
  const t = useTheme(); const { username } = useAuth(); const [msgs, setMsgs] = useState<any[] | null>(null); const [text, setText] = useState(''); const [err, setErr] = useState(''); const sv = useRef<ScrollView>(null);
  const load = useCallback(async () => { try { const r = await get(`/api/comm/channels/${channel.id}/messages`); setMsgs(Array.isArray(r) ? r : []); setErr(''); } catch (e) { setErr(errorText(e)); } }, [channel.id]);
  useEffect(() => { load(); const id = setInterval(load, 5000); return () => clearInterval(id); }, [load]);
  const send = async () => { const b = text.trim(); if (!b) return; try { await post(`/api/comm/channels/${channel.id}/messages`, { body: b }); setText(''); await load(); } catch (e) { setErr(errorText(e)); } };
  return <Screen scroll={false}>
    <View style={{ padding: 16, paddingBottom: 6 }}><Button label="← Retour" kind="ghost" onPress={onBack} /><H1>{channel.kind === 'DIRECT' ? '@ ' : '# '}{channel.name}</H1></View>
    <ScrollView ref={sv} style={{ flex: 1 }} contentContainerStyle={{ padding: 16 }} onContentSizeChange={() => sv.current?.scrollToEnd({ animated: false })}>
      <ErrorBox text={err} />{msgs === null && !err ? <Loading /> : msgs?.length === 0 ? <Empty text="Aucun message. Écrivez le premier." /> : msgs?.filter(m => !m.deleted).map(m => { const me = m.author === username;
        return <View key={m.id} style={{ alignSelf: me ? 'flex-end' : 'flex-start', maxWidth: '82%', marginBottom: 8 }}>
          {!me && <P small color={t.text2}>{m.author}</P>}<View style={{ backgroundColor: me ? t.accent : t.surface2, borderRadius: 14, padding: 10 }}><P color={me ? t.accentText : t.ink}>{m.body}</P></View>
          <P small color={t.text2} style={{ alignSelf: me ? 'flex-end' : 'flex-start' }}>{new Date(m.createdAt).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' })}</P></View>; })}
    </ScrollView>
    <View style={{ padding: 12, flexDirection: 'row', gap: 8, alignItems: 'flex-end', borderTopColor: t.line, borderTopWidth: 1 }}><View style={{ flex: 1 }}><Field label="Message" value={text} onChangeText={setText} multiline /></View><View style={{ marginBottom: 12 }}><Button label="Envoyer" onPress={send} disabled={!text.trim()} /></View></View></Screen>;
}
