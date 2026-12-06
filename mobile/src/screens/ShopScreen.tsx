import React, { useCallback, useEffect, useState } from 'react';
import { Image, Pressable, View } from 'react-native';
import { Screen, H1, Sub, Card, P, Button, Field, ErrorBox, Loading, Empty, Badge } from '../ui';
import { get, page, errorText } from '../api';
import { CATEGORY_LABEL, money, unitPrice, discount, CartLine } from '../domain';
import { PHOTO } from '../photos';
import { useTheme } from '../theme';
import { useCart } from '../cart';

export function ShopScreen({ navigation }: any) {
  const [items, setItems] = useState<any[] | null>(null); const [err, setErr] = useState(''); const [ref, setRef] = useState(false);
  const load = useCallback(async () => { setRef(true); try { setItems(page(await get('/api/products', { size: 100, active: true })).filter(p => p.active !== false)); setErr(''); } catch (e) { setErr(errorText(e)); } finally { setRef(false); } }, []);
  useEffect(() => { load(); }, [load]);
  return <Screen onRefresh={load} refreshing={ref}>
    <H1>Boutique</H1><Sub>Choisissez un produit, personnalisez-le, commandez.</Sub>
    <ErrorBox text={err} />
    {items === null && !err ? <Loading /> : items?.length === 0 ? <Empty text="Aucun produit disponible." /> : items?.map(p => <Card key={p.id} onPress={() => navigation.navigate('Product', { product: p })} style={{ padding: 0, overflow: 'hidden' }}>
      <Image source={PHOTO[p.category] ?? PHOTO.TSHIRT} accessibilityLabel={p.name} style={{ width: '100%', height: 170 }} resizeMode="cover" />
      <View style={{ padding: 14 }}><P bold>{p.name}</P><P small color="#8a8174">{CATEGORY_LABEL[p.category] ?? p.category} · à partir de {money(p.basePrice)}</P></View></Card>)}
  </Screen>;
}

const PLACEMENTS = ['Poitrine', 'Dos', 'Manche', 'Face avant'];
export function ProductScreen({ route, navigation }: any) {
  const p = route.params.product; const t = useTheme(); const cart = useCart();
  const [variants, setVariants] = useState<any[] | null>(null); const [err, setErr] = useState('');
  const [color, setColor] = useState(''); const [qty, setQty] = useState<Record<string, number>>({}); const [text, setText] = useState(''); const [place, setPlace] = useState(PLACEMENTS[0]); const [added, setAdded] = useState(false);
  useEffect(() => { get(`/api/products/${p.id}/variants`, { size: 100 }).then(r => { const v = page(r).filter(x => x.active !== false); setVariants(v); setColor(v[0]?.color ?? ''); }).catch(e => setErr(errorText(e))); }, [p.id]);
  const colors = Array.from(new Set((variants ?? []).map(v => v.color))); const sizes = (variants ?? []).filter(v => v.color === color);
  const total = Object.values(qty).reduce((a, b) => a + b, 0);
  const sum = (variants ?? []).reduce((s, v) => s + (qty[v.id] || 0) * unitPrice(+p.basePrice, +(v.extraPrice || 0), total), 0);
  const setQ = (id: string, d: number) => setQty(q => ({ ...q, [id]: Math.max(0, Math.min(999, (q[id] || 0) + d)) }));
  const add = () => {
    const lines: CartLine[] = (variants ?? []).filter(v => (qty[v.id] || 0) > 0).map(v => ({ variantId: v.id, label: `${p.name} ${v.color} ${v.size}`, qty: qty[v.id], unit: unitPrice(+p.basePrice, +(v.extraPrice || 0), total), design: { text, placement: place } }));
    cart.add(lines); setQty({}); setAdded(true);
  };
  return <Screen pad={false}>
    <Image source={PHOTO[p.category] ?? PHOTO.TSHIRT} accessibilityLabel={p.name} style={{ width: '100%', height: 260 }} resizeMode="cover" />
    <View style={{ padding: 16 }}>
      <H1>{p.name}</H1><Sub>{CATEGORY_LABEL[p.category] ?? p.category} · {money(p.basePrice)} l'unité. Remise : -5 % dès 50 pièces, -10 % dès 100.</Sub>
      <ErrorBox text={err} />{variants === null && !err ? <Loading /> : null}
      {colors.length > 0 && <><P bold>Couleur</P><View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8, marginVertical: 8 }}>{colors.map(c => <Pressable key={c} accessibilityRole="button" accessibilityState={{ selected: c === color }} onPress={() => setColor(c)} style={{ paddingVertical: 8, paddingHorizontal: 14, borderRadius: 999, borderWidth: 1, borderColor: c === color ? t.accent : t.line, backgroundColor: c === color ? t.accent + '22' : t.surface }}><P small bold>{c}</P></Pressable>)}</View></>}
      {sizes.length > 0 && <Card><P bold>Quantités par taille</P>{sizes.map(v => <View key={v.id} style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginTop: 10 }}>
        <View><P bold>{v.size}</P><P small color={t.text2}>{money(unitPrice(+p.basePrice, +(v.extraPrice || 0), total))}</P></View>
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: 12 }}>
          <Pressable accessibilityLabel={`Moins ${v.size}`} onPress={() => setQ(v.id, -1)} style={{ width: 36, height: 36, borderRadius: 18, borderWidth: 1, borderColor: t.line, alignItems: 'center', justifyContent: 'center' }}><P bold>−</P></Pressable>
          <P bold style={{ minWidth: 28, textAlign: 'center' }}>{qty[v.id] || 0}</P>
          <Pressable accessibilityLabel={`Plus ${v.size}`} onPress={() => setQ(v.id, 1)} style={{ width: 36, height: 36, borderRadius: 18, backgroundColor: t.accent, alignItems: 'center', justifyContent: 'center' }}><P bold color={t.accentText}>+</P></Pressable></View></View>)}</Card>}
      <Field label="Texte à imprimer (optionnel)" value={text} onChangeText={setText} maxLength={60} placeholder="Ex : Team Atlas 2026" />
      <P bold>Emplacement</P><View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8, marginVertical: 8 }}>{PLACEMENTS.map(x => <Pressable key={x} onPress={() => setPlace(x)} accessibilityRole="button" accessibilityState={{ selected: x === place }} style={{ paddingVertical: 7, paddingHorizontal: 12, borderRadius: 999, borderWidth: 1, borderColor: x === place ? t.accent : t.line }}><P small bold>{x}</P></Pressable>)}</View>
      {discount(total) > 0 && <Badge tone="ok" label={`Remise ${discount(total) * 100} % appliquée`} />}
      <P bold style={{ marginTop: 12 }}>{total} pièce(s) · {money(sum)}</P>
      <Button label="Ajouter au panier" onPress={add} disabled={total === 0} />
      {added && <><P small color={t.ok} style={{ marginTop: 8 }}>✓ Ajouté au panier.</P><Button label="Voir le panier" kind="ghost" onPress={() => navigation.getParent()?.navigate('Panier')} /></>}
    </View></Screen>;
}
