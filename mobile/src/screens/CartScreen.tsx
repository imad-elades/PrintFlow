import React, { useState } from 'react';
import { View } from 'react-native';
import { Screen, H1, Sub, Card, P, Button, Field, ErrorBox, Empty } from '../ui';
import { useCart } from '../cart';
import { cartTotal, money, orderPayload } from '../domain';
import { post, errorText } from '../api';
import { useTheme } from '../theme';

export default function CartScreen({ navigation }: any) {
  const { lines, remove, clear } = useCart(); const t = useTheme();
  const [date, setDate] = useState(''); const [busy, setBusy] = useState(false); const [err, setErr] = useState(''); const [done, setDone] = useState<any>(null);
  const validDate = date === '' || /^\d{4}-\d{2}-\d{2}$/.test(date);
  const checkout = async () => {
    setBusy(true); setErr('');
    try { const o = await post('/api/orders/mine', orderPayload(lines, date || null)); clear(); setDone(o.order ?? o); }
    catch (e) { setErr(errorText(e)); } finally { setBusy(false); }
  };
  if (done) return <Screen><H1>Commande envoyée</H1><Sub>Votre commande {done.orderNumber} est enregistrée. Il ne reste qu'à la payer.</Sub>
    <Button label="Payer maintenant" onPress={() => { const o = done; setDone(null); navigation.navigate('Commandes', { screen: 'Pay', params: { order: o } }); }} />
    <Button label="Voir mes commandes" kind="ghost" onPress={() => { setDone(null); navigation.navigate('Commandes', { screen: 'MyOrders' }); }} /></Screen>;
  return <Screen><H1>Panier</H1><Sub>Vérifiez vos articles avant de commander.</Sub><ErrorBox text={err} />
    {lines.length === 0 ? <Empty text="Votre panier est vide. Ajoutez un produit depuis la boutique." /> : <>
      {lines.map((l, i) => <Card key={i}><View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><View style={{ flex: 1, paddingRight: 8 }}><P bold>{l.label}</P><P small color={t.text2}>{l.qty} × {money(l.unit)}{l.design.text ? ` · « ${l.design.text} » (${l.design.placement})` : ''}</P></View><P bold>{money(l.qty * l.unit)}</P></View>
        <Button label="Retirer" kind="ghost" onPress={() => remove(i)} /></Card>)}
      <Field label="Date souhaitée (AAAA-MM-JJ, optionnel)" value={date} onChangeText={setDate} placeholder="2026-12-24" keyboardType="numbers-and-punctuation" />
      {!validDate && <ErrorBox text="Format de date attendu : AAAA-MM-JJ." />}
      <P bold style={{ fontSize: 20, marginTop: 6 }}>Total : {money(cartTotal(lines))}</P>
      <Button label="Commander" onPress={checkout} busy={busy} disabled={!validDate} /></>}
  </Screen>;
}
