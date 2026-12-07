import React, { useCallback, useEffect, useState } from 'react';
import { Alert, Image, Platform, Switch, View } from 'react-native';
import * as WebBrowser from 'expo-web-browser';
import * as ImagePicker from 'expo-image-picker';
import * as ImageManipulator from 'expo-image-manipulator';
import { Screen, H1, Sub, Card, P, Button, Field, ErrorBox, Loading } from '../ui';
import { useAuth } from '../auth';
import { API_URL, WEB_URL } from '../config';
import { useTheme } from '../theme';
import { api, errorText, upload } from '../api';
import { initials, photoUrl, Profile, ProfileForm, toForm, validateProfile } from '../profileUtil';
import { getBioSupport, isBioEnabled, setBioEnabled } from '../biometric';
import { bioSupportMessage, BioSupport } from '../biometricUtil';

export default function ProfileScreen() {
  const { username, roles, logout, token } = useAuth(); const t = useTheme();
  const [p, setP] = useState<Profile | null>(null); const [form, setForm] = useState<ProfileForm>(toForm(null));
  const [errs, setErrs] = useState<Record<string, string>>({}); const [msg, setMsg] = useState(''); const [busy, setBusy] = useState(false);
  const [bio, setBio] = useState(false); const [support, setSupport] = useState<BioSupport>({ available: false, reason: 'no-hardware' });

  const load = useCallback(async () => {
    try { const r = await api<Profile>('GET', '/api/profile/me'); setP(r); setForm(toForm(r)); setMsg(''); } catch (e) { setMsg(errorText(e)); }
  }, []);
  useEffect(() => { load(); }, [load]);
  useEffect(() => { (async () => { setSupport(await getBioSupport()); setBio(!!username && await isBioEnabled(username)); })(); }, [username]);

  const save = async () => {
    const v = validateProfile(form); setErrs(v); if (Object.keys(v).length) return;
    setBusy(true); try { const r = await api<Profile>('PUT', '/api/profile/me', form); setP(r); setMsg('Profil enregistré.'); } catch (e) { setMsg(errorText(e)); } finally { setBusy(false); }
  };
  const pickPhoto = async () => {
    const perm = await ImagePicker.requestMediaLibraryPermissionsAsync();
    if (!perm.granted) { setMsg("Autorisez l'accès aux photos pour choisir une image."); return; }
    const res = await ImagePicker.launchImageLibraryAsync({ mediaTypes: ImagePicker.MediaTypeOptions.Images, allowsEditing: true, aspect: [1, 1], quality: 1 });
    if (res.canceled || !res.assets[0]) return;
    setBusy(true);
    try {
      // 512 px, JPEG: always well under the 512 KB server limit
      const small = await ImageManipulator.manipulateAsync(res.assets[0].uri, [{ resize: { width: 512, height: 512 } }], { compress: 0.7, format: ImageManipulator.SaveFormat.JPEG });
      const fd = new FormData(); fd.append('file', { uri: small.uri, name: 'photo.jpg', type: 'image/jpeg' } as any);
      setP(await upload<Profile>('PUT', '/api/profile/me/photo', fd)); setMsg('Photo mise à jour.');
    } catch (e) { setMsg(errorText(e)); } finally { setBusy(false); }
  };
  const removePhoto = async () => { setBusy(true); try { setP(await api<Profile>('DELETE', '/api/profile/me/photo')); setMsg('Photo supprimée.'); } catch (e) { setMsg(errorText(e)); } finally { setBusy(false); } };
  const toggleBio = async (on: boolean) => {
    if (on && !support.available) { Alert.alert('Biométrie indisponible', bioSupportMessage(support)); return; }
    const ok = await setBioEnabled(username, on); if (ok) setBio(on); else setMsg('Vérification biométrique annulée, réglage inchangé.');
  };

  if (!p && !msg) return <Screen><Loading /></Screen>;
  const url = p ? photoUrl(API_URL, p) : null;
  const set = (k: keyof ProfileForm) => (v: string) => setForm(f => ({ ...f, [k]: v }));
  return <Screen onRefresh={load}><H1>Profil</H1><Sub>{username} · {roles.join(', ') || '—'}</Sub>
    <Card>
      <View style={{ alignItems: 'center', marginBottom: 10 }}>
        {url ? <Image accessibilityLabel="Photo de profil" source={{ uri: url, headers: token ? { Authorization: `Bearer ${token}` } : undefined }} style={{ width: 96, height: 96, borderRadius: 48, backgroundColor: t.surface2 }} />
          : <View style={{ width: 96, height: 96, borderRadius: 48, backgroundColor: t.accent, alignItems: 'center', justifyContent: 'center' }}><P bold color={t.accentText} style={{ fontSize: 30 }}>{initials({ displayName: form.displayName, username })}</P></View>}
      </View>
      <Button label={url ? 'Changer la photo' : 'Ajouter une photo'} kind="ghost" onPress={pickPhoto} busy={busy} />
      {url ? <><View style={{ height: 8 }} /><Button label="Supprimer la photo" kind="ghost" onPress={removePhoto} busy={busy} /></> : null}
    </Card>
    <Card>
      <Field label="Nom affiché" value={form.displayName} onChangeText={set('displayName')} />{errs.displayName ? <P small color={t.bad}>{errs.displayName}</P> : null}
      <Field label="Téléphone" value={form.phone} onChangeText={set('phone')} keyboardType="phone-pad" />{errs.phone ? <P small color={t.bad}>{errs.phone}</P> : null}
      <Field label="E-mail de contact" value={form.contactEmail} onChangeText={set('contactEmail')} keyboardType="email-address" autoCapitalize="none" />{errs.contactEmail ? <P small color={t.bad}>{errs.contactEmail}</P> : null}
      <Field label="Fonction" value={form.jobTitle} onChangeText={set('jobTitle')} />{errs.jobTitle ? <P small color={t.bad}>{errs.jobTitle}</P> : null}
      <Button label="Enregistrer" onPress={save} busy={busy} />
    </Card>
    {msg ? <ErrorBox text={msg} /> : null}
    {Platform.OS !== 'web' && <Card>
      <View style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' }}>
        <View style={{ flex: 1, paddingRight: 12 }}><P bold>Déverrouillage biométrique</P><P small color={t.text2}>Empreinte ou visage pour rouvrir l'application. Votre session reste la même : la biométrie ne remplace pas le mot de passe.</P></View>
        <Switch accessibilityLabel="Déverrouillage biométrique" value={bio} onValueChange={toggleBio} />
      </View>{!support.available ? <P small color={t.text2} style={{ marginTop: 6 }}>{bioSupportMessage(support)}</P> : null}
    </Card>}
    <Card><P small color={t.text2}>Serveur</P><P>{API_URL}</P></Card>
    <Button label="Ouvrir le site PrintFlow" kind="ghost" onPress={() => WebBrowser.openBrowserAsync(WEB_URL)} />
    <Button label="Se déconnecter" kind="danger" onPress={logout} />
    <P small color={t.text2} style={{ marginTop: 18, textAlign: 'center' }}>PrintFlow mobile 1.1.0</P></Screen>;
}
