import React, { useState } from 'react';
import { Screen, H1, Sub, Card, P, Button, ErrorBox, Empty } from '../ui';
import { useAuth } from '../auth';
import { errorText } from '../api';
import { docsFor } from '../roles';
import { downloadAndShare } from '../files';
import { useTheme } from '../theme';

/** Exports offered for the user's roles (same list as the server allows). Files are fetched with the bearer token and shared via the system sheet. */
export function DocumentsScreen() {
  const { roles, getToken } = useAuth(); const t = useTheme(); const [busy, setBusy] = useState(''); const [err, setErr] = useState(''); const [ok, setOk] = useState('');
  const docs = docsFor(roles);
  const go = async (d: ReturnType<typeof docsFor>[number]) => { setBusy(d.key); setErr(''); setOk(''); try { const tk = await getToken(); if (!tk) throw new Error('Session expirée.'); await downloadAndShare(d.path, d.file, tk); setOk(`${d.label} : prêt.`); } catch (e: any) { setErr(e?.status ? errorText(e) : String(e?.message ?? e)); } finally { setBusy(''); } };
  return <Screen><H1>Documents</H1><Sub>Exports PDF et CSV. Les bons de commande, de livraison et devis sont dans le détail d'une commande ou d'un devis.</Sub><ErrorBox text={err} />{ok ? <P color={t.ok}>{ok}</P> : null}
    {docs.length === 0 ? <Empty text="Aucun export pour votre rôle." /> : docs.map(d => <Card key={d.key}><P bold>{d.label}</P><Button label="Télécharger / partager" busy={busy === d.key} onPress={() => go(d)} /></Card>)}</Screen>;
}
