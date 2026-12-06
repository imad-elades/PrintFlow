import React, { useCallback, useEffect, useState } from 'react';
import { View } from 'react-native';
import * as WebBrowser from 'expo-web-browser';
import { Screen, H1, Sub, Card, P, Button, Field, ErrorBox, Loading, Empty, Badge, Timeline } from '../ui';
import { get, post, page, errorText } from '../api';
import { ORDER_LABEL, ORDER_STEPS, money, stepIndex, luhn } from '../domain';
import { WEB_URL } from '../config';
import { useTheme } from '../theme';

export function MyOrdersScreen({ navigation }: any) {
  const [orders, setOrders] = useState<any[] | null>(null); const [paid, setPaid] = useState<Set<string>>(new Set()); const [err, setErr] = useState(''); const [ref, setRef] = useState(false); const t = useTheme();
  const load = useCallback(async () => {
    setRef(true);
    try { setOrders(page(await get('/api/orders/mine', { size: 50 }))); setErr(''); } catch (e: any) { setErr(e?.status === 404 ? 'Aucun profil client n\'est lié à ce compte.' : errorText(e)); }
    try { setPaid(new Set((await get<any[]>('/api/payments/mine')).filter(p => p.status === 'SUCCEEDED').map(p => p.orderId))); } catch { /* payment state is optional */ }
    setRef(false);
  }, []);
  useEffect(() => { const u = navigation.addListener('focus', load); load(); return u; }, [load, navigation]);
  return <Screen onRefresh={load} refreshing={ref}><H1>Mes commandes</H1><Sub>Suivi de fabrication et paiement.</Sub><ErrorBox text={err} />
    {orders === null && !err ? <Loading /> : orders?.length === 0 ? <Empty text="Aucune commande pour l'instant. Rendez-vous dans la boutique." /> : orders?.map(o => <Card key={o.id} onPress={() => navigation.navigate('OrderDetail', { id: o.id })}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><P bold>{o.orderNumber}</P><P bold>{money(o.totalAmount)}</P></View>
      <P small color={t.text2}>Créée le {String(o.createdAt ?? '').slice(0, 10)}</P>
      {o.status === 'CANCELLED' ? <P small color={t.bad}>Commande annulée</P> : <Timeline steps={ORDER_STEPS} labels={ORDER_LABEL} index={stepIndex(o.status)} />}
      <View style={{ marginTop: 10 }}>{paid.has(o.id) ? <Badge tone="ok" label="✓ Payée" /> : o.status !== 'CANCELLED' ? <Button label={`Payer ${money(o.totalAmount)}`} onPress={() => navigation.navigate('Pay', { order: o })} /> : null}</View></Card>)}
  </Screen>;
}

export function OrderDetailScreen({ route }: any) {
  const [d, setD] = useState<any>(null); const [err, setErr] = useState(''); const t = useTheme();
  useEffect(() => { get(`/api/orders/${route.params.id}`).then(setD).catch(e => setErr(errorText(e))); }, [route.params.id]);
  const o = d?.order ?? d; const items = d?.items ?? d?.lines ?? [];
  return <Screen><ErrorBox text={err} />{!d && !err ? <Loading /> : o && <><H1>{o.orderNumber}</H1><Sub>{ORDER_LABEL[o.status] ?? o.status} · {money(o.totalAmount)}</Sub>
    <Card><Timeline steps={ORDER_STEPS} labels={ORDER_LABEL} index={stepIndex(o.status)} /></Card>
    {items.map((i: any, k: number) => <Card key={i.id ?? k}><P bold>{i.productName ?? i.description ?? 'Article'} × {i.quantity}</P>{i.unitPrice != null && <P small color={t.text2}>{money(i.unitPrice)} l'unité</P>}</Card>)}
    {(d?.history ?? []).length > 0 && <><P bold>Historique</P>{d.history.map((h: any, k: number) => <P key={k} small color={t.text2}>{String(h.createdAt ?? h.at ?? '').slice(0, 16).replace('T', ' ')} · {ORDER_LABEL[h.toStatus] ?? h.toStatus}</P>)}</>}</>}</Screen>;
}

export function PayScreen({ route, navigation }: any) {
  const order = route.params.order; const t = useTheme();
  const [methods, setMethods] = useState<any[]>([]); const [method, setMethod] = useState(''); const [mode, setMode] = useState('test');
  const [num, setNum] = useState('4242 4242 4242 4242'); const [mm, setMm] = useState('12'); const [yy, setYy] = useState(String(new Date().getFullYear() + 2)); const [cvc, setCvc] = useState('123');
  const [busy, setBusy] = useState(false); const [err, setErr] = useState(''); const [ok, setOk] = useState('');
  useEffect(() => { get('/api/payments/config').then(c => { setMode(c.mode); setMethods(c.methods ?? []); setMethod(c.methods?.[0]?.code ?? ''); }).catch(e => setErr(errorText(e))); }, []);
  const cur = methods.find(m => m.code === method);
  const wrap = async (f: () => Promise<void>) => { setBusy(true); setErr(''); try { await f(); } catch (e: any) { setErr(e?.message && !e?.status && e.status !== 0 ? errorText(e) : e?.message ?? errorText(e)); } finally { setBusy(false); } };
  const intent = (m: string) => post('/api/payments/intents', { orderId: order.id, method: m });
  const confirm = () => wrap(async () => {
    if (method === 'COD' || method === 'BANK_TRANSFER') { await intent(method); setOk(method === 'COD' ? `Commande confirmée. Vous payez ${money(order.totalAmount)} à la livraison.` : `Commande enregistrée. Elle sera confirmée dès réception de votre virement de ${money(order.totalAmount)}.`); return; }
    if (method === 'TEST_CARD') {
      if (!luhn(num)) throw new Error('Numéro de carte invalide.');
      const p = await intent('TEST_CARD'); const r = await post(`/api/payments/${p.id}/pay`, { cardNumber: num.replace(/\s/g, ''), expMonth: +mm, expYear: +yy, cvc, email: null });
      if (r.status === 'SUCCEEDED') setOk('Paiement accepté. Un reçu est envoyé par e-mail.'); else { setErr(r.failureReason || 'Paiement refusé.'); await post(`/api/payments/${p.id}/retry`).catch(() => {}); } return;
    }
    if (method === 'PAYPAL') { const p = await intent('PAYPAL'); const r = await post(`/api/payments/${p.id}/paypal-order`); await WebBrowser.openBrowserAsync(r.approveUrl); setOk('Retour de PayPal : ouvrez « Mes commandes » pour voir la confirmation.'); return; }
    // CMI (3-D Secure POST form) and YouCan Pay (hosted JS form) need a web page: finish on the website, signed in with the same account.
    await WebBrowser.openBrowserAsync(WEB_URL + '/my-orders'); setOk('Terminez le paiement sur la page web, puis revenez ici.');
  });
  return <Screen><H1>Payer {order.orderNumber}</H1><Sub>{money(order.totalAmount)}{mode === 'test' ? ' · mode test, aucun débit réel' : ''}</Sub><ErrorBox text={err} />
    {ok ? <><Card><P bold color={t.ok}>✓ {ok}</P></Card><Button label="Retour à mes commandes" onPress={() => navigation.navigate('MyOrders')} /></> : <>
      {methods.length === 0 && !err ? <Loading /> : methods.map(m => <Card key={m.code} onPress={() => setMethod(m.code)} style={{ borderColor: m.code === method ? t.accent : t.line, borderWidth: m.code === method ? 2 : 1 }}><P bold>{m.label}</P><P small color={t.text2}>{m.hint}</P></Card>)}
      {method === 'BANK_TRANSFER' && cur?.rib && <Card><P small color={t.text2}>RIB</P><P bold>{cur.rib}</P></Card>}
      {method === 'TEST_CARD' && <Card><Field label="Numéro de carte (test)" value={num} onChangeText={setNum} keyboardType="number-pad" /><View style={{ flexDirection: 'row', gap: 10 }}>
        <View style={{ flex: 1 }}><Field label="Mois" value={mm} onChangeText={setMm} keyboardType="number-pad" maxLength={2} /></View><View style={{ flex: 1 }}><Field label="Année" value={yy} onChangeText={setYy} keyboardType="number-pad" maxLength={4} /></View><View style={{ flex: 1 }}><Field label="CVC" value={cvc} onChangeText={setCvc} keyboardType="number-pad" maxLength={4} /></View></View></Card>}
      {method !== '' && <Button label={method === 'COD' ? 'Confirmer (paiement à la livraison)' : method === 'BANK_TRANSFER' ? 'J\'ai effectué le virement' : method === 'TEST_CARD' ? `Payer ${money(order.totalAmount)}` : 'Continuer vers le paiement'} onPress={confirm} busy={busy} />}</>}
  </Screen>;
}
