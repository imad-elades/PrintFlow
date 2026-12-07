import React, { useState } from 'react';
import { Pressable, View, Text } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { Screen, Button, Field, ErrorBox, P } from '../ui';
import { useAuth } from '../auth';
import { useTheme } from '../theme';
import { CONFIG_ERROR, DEV_PASSWORD_LOGIN } from '../config';

export default function LoginScreen({ onBack }: { onBack?: () => void }) {
  const { loginPkce, loginPassword, pkceReady } = useAuth(); const t = useTheme();
  const [u, setU] = useState(''); const [p, setP] = useState(''); const [err, setErr] = useState(''); const [busy, setBusy] = useState(false);
  const run = async (f: () => Promise<any>) => { setBusy(true); setErr(''); try { await f(); } catch (e: any) { setErr(e?.message ?? 'Connexion impossible.'); } finally { setBusy(false); } };
  return <Screen>
    {onBack && (
      <Pressable
        accessibilityRole="button"
        accessibilityLabel="Retour à l'accueil"
        onPress={onBack}
        style={{ flexDirection: 'row', alignItems: 'center', gap: 6, alignSelf: 'flex-start', paddingVertical: 6 }}
      >
        <Ionicons name="arrow-back" size={18} color={t.text2} />
        <Text style={{ color: t.text2, fontSize: 14, fontWeight: '600' }}>Accueil</Text>
      </Pressable>
    )}
    <View style={{ paddingTop: onBack ? 24 : 48, paddingBottom: 28 }}>
      <Text style={{ color: t.accent, fontWeight: '700', letterSpacing: 1.5, fontSize: 12 }}>PRINTFLOW</Text>
      <Text style={{ color: t.ink, fontSize: 38, lineHeight: 42, fontWeight: '700', fontFamily: 'serif', marginTop: 10 }}>Votre marque sur chaque textile.</Text>
      <Text style={{ color: t.text2, fontSize: 16, marginTop: 12, lineHeight: 23 }}>Commandez, payez et suivez la fabrication de vos impressions. Pour les équipes : tâches, stocks et machines de l'atelier.</Text>
    </View>
    <ErrorBox text={err || CONFIG_ERROR || ''} />
    <Button label="Se connecter" onPress={() => run(loginPkce)} busy={busy} disabled={!pkceReady} />
    <P small color={t.text2} style={{ marginTop: 10, textAlign: 'center' }}>Connexion sécurisée via Keycloak (PKCE). Aucun mot de passe n'est stocké dans l'application.</P>
    {DEV_PASSWORD_LOGIN && <View style={{ marginTop: 28 }}><P bold>Mode démo</P><P small color={t.text2}>Connexion directe (développement uniquement).</P>
      <View style={{ height: 10 }} /><Field label="Utilisateur" value={u} onChangeText={setU} autoCapitalize="none" autoCorrect={false} testID="dev-user" />
      <Field label="Mot de passe" value={p} onChangeText={setP} secureTextEntry testID="dev-pass" />
      <Button label="Connexion directe" kind="ghost" onPress={() => run(() => loginPassword(u.trim(), p))} busy={busy} disabled={!u || !p} /></View>}
  </Screen>;
}
