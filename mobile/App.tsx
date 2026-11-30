import React, { useEffect, useState } from 'react';
import { SafeAreaView, Text, View, Button, FlatList, TextInput, StyleSheet, Alert } from 'react-native';
import { useKeycloakLogin, getToken, logout, roles } from './src/auth';
import { api } from './src/api';

type Row = Record<string, any>;

function CustomerSpace() {
  const [products, setProducts] = useState<Row[]>([]);
  const [orders, setOrders] = useState<Row[]>([]);
  const [tab, setTab] = useState<'catalog' | 'orders'>('orders');
  useEffect(() => {
    api('/api/products?size=50').then(p => setProducts(p.content ?? p)).catch(e => Alert.alert('Erreur', e.message));
    api('/api/orders/mine').then(p => setOrders(p.content ?? p)).catch(e => Alert.alert('Erreur', e.message));
  }, []);
  return (
    <View style={{ flex: 1 }}>
      <View style={s.row}><Button title="Mes commandes" onPress={() => setTab('orders')} /><Button title="Catalogue" onPress={() => setTab('catalog')} /></View>
      {tab === 'orders'
        ? <FlatList data={orders} keyExtractor={o => o.id} renderItem={({ item }) => <Text style={s.item}>{item.orderNumber} · {item.status} · {item.totalAmount} MAD</Text>} />
        : <FlatList data={products} keyExtractor={o => o.id} renderItem={({ item }) => <Text style={s.item}>{item.name} · {item.basePrice} MAD</Text>} />}
    </View>
  );
}

function OperatorSpace() {
  const [tasks, setTasks] = useState<Row[]>([]);
  const [desc, setDesc] = useState('');
  const load = () => api('/api/production-operations/mine').then(setTasks).catch(e => Alert.alert('Erreur', e.message));
  useEffect(() => { load(); }, []);
  const act = (id: string, a: string, body?: unknown) => api(`/api/production-operations/${id}/${a}`, 'POST', body).then(load).catch(e => Alert.alert('Erreur', e.message));
  return (
    <FlatList data={tasks} keyExtractor={t => t.id} ListHeaderComponent={<TextInput style={s.input} placeholder="Description d'incident" value={desc} onChangeText={setDesc} />}
      renderItem={({ item }) => (
        <View style={s.card}>
          <Text style={s.item}>{item.sequence}. {item.name} · {item.status} · {item.completedQuantity}/{item.plannedQuantity}</Text>
          <View style={s.row}>
            <Button title="Démarrer" onPress={() => act(item.id, 'start')} />
            <Button title="Terminer" onPress={() => act(item.id, 'complete', { completedQuantity: item.plannedQuantity, goodQuantity: item.plannedQuantity, rejectedQuantity: 0 })} />
            <Button title="Incident" color="#c0392b" onPress={() => desc
              ? api('/api/incidents', 'POST', { operationId: item.id, productionOrderId: item.productionOrderId, severity: 'MEDIUM', description: desc }).then(() => setDesc('')).catch(e => Alert.alert('Erreur', e.message))
              : Alert.alert('Décrivez l\'incident')} />
          </View>
        </View>)} />
  );
}

export default function App() {
  const [token, setToken] = useState<string | null>(null);
  const { login, ready } = useKeycloakLogin();
  useEffect(() => { getToken().then(setToken); }, []);
  if (!token) return <SafeAreaView style={s.c}><Text style={s.h}>PrintFlow</Text><Button disabled={!ready} title="Se connecter" onPress={async () => setToken(await login())} /></SafeAreaView>;
  const r = roles(token);
  return (
    <SafeAreaView style={s.c}>
      <View style={s.row}><Text style={s.h}>PrintFlow</Text><Button title="Déconnexion" onPress={async () => { await logout(); setToken(null); }} /></View>
      {r.includes('ROLE_OPERATOR') ? <OperatorSpace /> : r.includes('ROLE_CUSTOMER') ? <CustomerSpace /> : <Text style={s.item}>Rôle non pris en charge sur mobile.</Text>}
    </SafeAreaView>
  );
}
const s = StyleSheet.create({ c: { flex: 1, padding: 16, paddingTop: 48 }, h: { fontSize: 22, fontWeight: '700' }, row: { flexDirection: 'row', justifyContent: 'space-between', marginVertical: 8 }, item: { paddingVertical: 8 }, card: { borderWidth: 1, borderColor: '#ddd', borderRadius: 8, padding: 8, marginVertical: 6 }, input: { borderWidth: 1, borderColor: '#ccc', padding: 8, marginBottom: 8 } });
