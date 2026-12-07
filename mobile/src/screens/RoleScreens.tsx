import React, { useRef, useState } from 'react';
import { Modal, Pressable, View } from 'react-native';
import { CameraView, useCameraPermissions } from 'expo-camera';
import { Screen, H1, Sub, Card, P, Button, Field, ErrorBox, Loading, Empty, Badge, Kpi, Grid, Segmented } from '../ui';
import { get, post, errorText } from '../api';
import { useAuth } from '../auth';
import { useTheme } from '../theme';
import { useList } from '../hooks';
import { can } from '../roles';
import { inspectionPayload } from '../domain';
import { buildStockMovementPayload, lookupMaterialByCode, materialStockView, MoveType } from '../stockScanUtil';

const pct = (v: any) => (Number(v) * 100).toFixed(1).replace('.', ',') + ' %';

/** Quality: conformity KPIs, recent inspections and an inspection form on a production order. */
export function QualityScreen() {
  const t = useTheme(); const ofs = useList('/api/production-orders', { size: 50 }); const ins = useList('/api/quality-inspections', { size: 15 });
  const [kpi, setKpi] = useState<any>(null); const [of, setOf] = useState<any>(null); const [n, setN] = useState('20'); const [d, setD] = useState('0'); const [msg, setMsg] = useState(''); const [err, setErr] = useState('');
  React.useEffect(() => { get('/api/quality/kpis').then(setKpi).catch(() => {}); }, [ins.rows]);
  const send = async () => { try { const body = inspectionPayload(of, Number(n), Number(d)); const r = await post('/api/quality-inspections', body); setMsg(`Contrôle enregistré : ${r?.inspection?.result ?? body.result}`); setErr(''); await ins.load(); } catch (e: any) { setErr(e?.message && !e?.status ? e.message : errorText(e)); } };
  return <Screen onRefresh={ins.load} refreshing={ins.ref}><H1>Qualité</H1><Sub>Saisie des contrôles et taux de conformité.</Sub>
    {kpi && <Grid><Kpi label="Conformité" value={pct(kpi.conformityRate)} tone="ok" /><Kpi label="Défauts / contrôlés" value={`${kpi.defectTotal}/${kpi.inspectedTotal}`} /></Grid>}
    <Card><P bold>Nouveau contrôle</P><P small color={t.text2}>Ordre de fabrication</P>
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginVertical: 8 }}>{(ofs.rows ?? []).filter(x => ['RELEASED', 'IN_PROGRESS', 'COMPLETED'].includes(x.status)).map(x => <Pressable key={x.id} onPress={() => setOf(x)}><Badge label={x.reference} tone={of?.id === x.id ? 'accent' : 'neutral'} /></Pressable>)}</View>
      <Field label="Pièces contrôlées" value={n} onChangeText={setN} keyboardType="number-pad" /><Field label="Pièces défectueuses" value={d} onChangeText={setD} keyboardType="number-pad" />
      <ErrorBox text={err} />{msg ? <P color={t.ok}>{msg}</P> : null}<Button label="Enregistrer le contrôle" disabled={!of} onPress={send} /></Card>
    <P bold>Derniers contrôles</P>{ins.rows === null && !ins.err ? <Loading /> : ins.rows?.length === 0 ? <Empty text="Aucun contrôle." /> : ins.rows?.map(x => <Card key={x.id}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><P bold>{x.defectQuantity}/{x.inspectedQuantity} défauts</P><Badge label={x.result} tone={x.result === 'PASSED' ? 'ok' : 'bad'} /></View><P small color={t.text2}>{x.inspector} · {String(x.inspectedAt ?? '').slice(0, 16).replace('T', ' ')}</P></Card>)}</Screen>;
}

/** Warehouse: stock levels with QR/barcode scanner + manual lookup fallback and quick receipt / issue movements. */
export function StockMovesScreen() {
  const t = useTheme();
  const { rows, err, ref, load, setErr } = useList('/api/stocks', { size: 200 });
  const [permission, requestPermission] = useCameraPermissions();
  const [scanning, setScanning] = useState(false);
  const scanLock = useRef(false);
  const [manualCode, setManualCode] = useState('');
  const [lookingUp, setLookingUp] = useState(false);
  const [selected, setSelected] = useState<any>(null);
  const [scanQty, setScanQty] = useState('');
  const [scanType, setScanType] = useState<MoveType>('RECEIPT');
  const [q, setQ] = useState<Record<string, string>>({});
  const [msg, setMsg] = useState('');

  const findByCode = async (rawCode: string) => {
    setLookingUp(true);
    setMsg('');
    const res = await lookupMaterialByCode(rawCode, encoded => get(`/api/materials/by-code/${encoded}`));
    setLookingUp(false);
    if (res.error || !res.material) {
      setErr(res.error || 'Code inconnu.');
      return;
    }
    setErr('');
    setSelected(res.material);
    setManualCode(res.code);
  };

  const openScanner = async () => {
    setErr('');
    if (!permission?.granted) {
      const res = await requestPermission();
      if (!res.granted) {
        setErr('Permission caméra refusée : utilisez la saisie manuelle du code ci-dessous.');
        return;
      }
    }
    scanLock.current = false;
    setScanning(true);
  };

  const onBarcodeScanned = ({ data }: { data: string }) => {
    if (scanLock.current) return;
    scanLock.current = true;
    setScanning(false);
    void findByCode(data);
  };

  const submitSelected = async () => {
    try {
      const payload = buildStockMovementPayload(selected, scanType, scanQty);
      await post('/api/stock-movements', payload);
      const view = materialStockView(selected, rows);
      setMsg(`${scanType === 'RECEIPT' ? 'Réception' : 'Sortie'} de ${payload.quantity} ${view.unit} : ${view.name}`);
      setScanQty('');
      setErr('');
      await load();
      if (view.sku) {
        const refreshed = await lookupMaterialByCode(view.barcode ?? view.sku, encoded => get(`/api/materials/by-code/${encoded}`));
        if (refreshed.material) setSelected(refreshed.material);
      }
    } catch (e: any) {
      setErr(e?.status ? errorText(e) : (e?.message ?? errorText(e)));
    }
  };

  const move = async (s: any, type: MoveType) => {
    try {
      const payload = buildStockMovementPayload(s, type, q[s.materialId] ?? '', 'Mobile');
      await post('/api/stock-movements', payload);
      setMsg(`${type === 'RECEIPT' ? 'Réception' : 'Sortie'} de ${payload.quantity} ${s.unit} : ${s.name}`);
      setQ({ ...q, [s.materialId]: '' });
      setErr('');
      await load();
    } catch (e: any) {
      setErr(e?.status ? errorText(e) : (e?.message ?? errorText(e)));
    }
  };

  const picked = selected ? materialStockView(selected, rows) : null;

  return <Screen onRefresh={load} refreshing={ref}><H1>Mouvements de stock</H1><Sub>Scan QR / code-barres, réception et sortie de matières.</Sub>
    <Card>
      <P bold>Scanner ou rechercher un code</P>
      <Button label="Scanner" onPress={openScanner} busy={lookingUp} />
      <View style={{ height: 10 }} />
      <Field label="Saisie manuelle (code-barres ou SKU)" value={manualCode} onChangeText={setManualCode} placeholder="Ex : 3760000123456 ou INK-01" autoCapitalize="characters" />
      <Button label="Chercher par code" kind="ghost" busy={lookingUp} onPress={() => findByCode(manualCode)} />
    </Card>
    <ErrorBox text={err} />{msg ? <P color={t.ok} style={{ marginBottom: 10 }}>{msg}</P> : null}
    {picked && <Card style={{ borderColor: t.accent, borderWidth: 2 }}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' }}><P bold>{picked.name}</P>{picked.low && <Badge label="Stock bas" tone="bad" />}</View>
      <P small color={t.text2}>{picked.sku}{picked.barcode ? ` · code ${picked.barcode}` : ''} · disponible {picked.available} {picked.unit}</P>
      <View style={{ height: 8 }} />
      <Segmented items={[{ key: 'RECEIPT' as MoveType, label: 'Réception' }, { key: 'ISSUE' as MoveType, label: 'Sortie' }]} value={scanType} onChange={setScanType} />
      <Field label={`Quantité (${picked.unit})`} value={scanQty} onChangeText={setScanQty} keyboardType="decimal-pad" placeholder="0" />
      <View style={{ flexDirection: 'row', gap: 8 }}>
        <View style={{ flex: 1 }}><Button label={scanType === 'RECEIPT' ? 'Valider réception' : 'Valider sortie'} onPress={submitSelected} /></View>
        <View style={{ flex: 1 }}><Button label="Effacer" kind="ghost" onPress={() => { setSelected(null); setScanQty(''); }} /></View>
      </View>
    </Card>}
    <Modal visible={scanning} animationType="slide" onRequestClose={() => setScanning(false)}>
      <View style={{ flex: 1, backgroundColor: '#000' }}>
        <CameraView style={{ flex: 1 }} facing="back" barcodeScannerSettings={{ barcodeTypes: ['qr', 'code128', 'ean13'] }} onBarcodeScanned={onBarcodeScanned} />
        <View style={{ padding: 18, backgroundColor: t.surface }}>
          <P bold>Visez le QR code ou le code-barres de la matière</P>
          <P small color={t.text2}>Formats : QR, Code 128, EAN-13</P>
          <Button label="Fermer / Saisie manuelle" kind="ghost" onPress={() => setScanning(false)} />
        </View>
      </View>
    </Modal>
    {rows === null && !err ? <Loading /> : rows?.length === 0 ? <Empty text="Aucune matière." /> : rows?.map(s => <Card key={s.materialId ?? s.sku}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><P bold>{s.name}</P>{s.low && <Badge label="Stock bas" tone="bad" />}</View>
      <P small color={t.text2}>{s.sku} · disponible {s.available ?? s.onHand} {s.unit} (seuil {s.minThreshold})</P>
      <Field label={`Quantité (${s.unit})`} value={q[s.materialId] ?? ''} onChangeText={v => setQ({ ...q, [s.materialId]: v })} keyboardType="decimal-pad" />
      <View style={{ flexDirection: 'row', gap: 8 }}><View style={{ flex: 1 }}><Button label="Réception" onPress={() => move(s, 'RECEIPT')} /></View><View style={{ flex: 1 }}><Button label="Sortie" kind="ghost" onPress={() => move(s, 'ISSUE')} /></View></View></Card>)}</Screen>;
}

const MST: Record<string, string> = { OPEN: 'Ouvert', IN_PROGRESS: 'En cours', DONE: 'Terminé', CANCELLED: 'Annulé' };
/** Maintenance: requests (most roles may open one), status changes (maintenance + admin only: others get 403 from the server). */
export function MaintenanceScreen() {
  const t = useTheme(); const { roles } = useAuth(); const orders = useList('/api/maintenance-orders', { size: 30 }, 20000); const machines = useList('/api/machines', { size: 100 });
  const [m, setM] = useState<any>(null); const [title, setTitle] = useState(''); const [prio, setPrio] = useState('MEDIUM'); const [err, setErr] = useState('');
  const run = async (f: () => Promise<any>) => { try { await f(); setErr(''); await orders.load(); } catch (e) { setErr(errorText(e)); } };
  const mine = can(roles, 'MAINT') && (roles.includes('MAINTENANCE') || roles.includes('ADMIN'));
  const name = (id: string) => machines.rows?.find(x => x.id === id)?.name ?? id.slice(0, 8);
  return <Screen onRefresh={orders.load} refreshing={orders.ref}><H1>Maintenance</H1><Sub>Demandes d'intervention sur les machines.</Sub><ErrorBox text={err || orders.err} />
    {orders.rows === null && !orders.err ? <Loading /> : orders.rows?.length === 0 ? <Empty text="Aucune intervention." /> : orders.rows?.map(o => <Card key={o.id}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><P bold>{o.title}</P><Badge label={MST[o.status] ?? o.status} tone={o.status === 'DONE' ? 'ok' : o.status === 'OPEN' ? 'warn' : 'accent'} /></View>
      <P small color={t.text2}>{name(o.machineId)} · priorité {o.priority} · demandé par {o.requestedBy}</P>
      {mine && (o.status === 'OPEN' || o.status === 'IN_PROGRESS') && <View style={{ flexDirection: 'row', gap: 8 }}>{o.status === 'OPEN' && <View style={{ flex: 1 }}><Button label="Démarrer" kind="ghost" onPress={() => run(() => post(`/api/maintenance-orders/${o.id}/status`, { status: 'IN_PROGRESS' }))} /></View>}
        <View style={{ flex: 1 }}><Button label="Clôturer" onPress={() => run(() => post(`/api/maintenance-orders/${o.id}/status`, { status: 'DONE' }))} /></View></View>}</Card>)}
    <Card><P bold>Nouvelle demande</P><P small color={t.text2}>Machine</P><View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginVertical: 8 }}>{(machines.rows ?? []).map(x => <Pressable key={x.id} onPress={() => setM(x)}><Badge label={x.code} tone={m?.id === x.id ? 'accent' : 'neutral'} /></Pressable>)}</View>
      <Field label="Problème" value={title} onChangeText={setTitle} /><View style={{ flexDirection: 'row', gap: 6, marginBottom: 6 }}>{['LOW', 'MEDIUM', 'HIGH'].map(p => <Pressable key={p} onPress={() => setPrio(p)}><Badge label={p} tone={prio === p ? 'accent' : 'neutral'} /></Pressable>)}</View>
      <Button label="Envoyer" disabled={!m || !title.trim()} onPress={() => run(async () => { await post('/api/maintenance-orders', { machineId: m.id, title: title.trim(), priority: prio }); setTitle(''); })} /></Card></Screen>;
}
