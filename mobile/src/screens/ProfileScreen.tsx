import React from 'react';
import * as WebBrowser from 'expo-web-browser';
import { Screen, H1, Sub, Card, P, Button } from '../ui';
import { useAuth } from '../auth';
import { API_URL, WEB_URL } from '../config';
import { useTheme } from '../theme';

export default function ProfileScreen() {
  const { username, roles, logout } = useAuth(); const t = useTheme();
  return <Screen><H1>Profil</H1><Sub>{username}</Sub>
    <Card><P small color={t.text2}>Rôles</P><P bold>{roles.join(', ') || '—'}</P></Card>
    <Card><P small color={t.text2}>Serveur</P><P>{API_URL}</P></Card>
    <Button label="Ouvrir le site PrintFlow" kind="ghost" onPress={() => WebBrowser.openBrowserAsync(WEB_URL)} />
    <Button label="Se déconnecter" kind="danger" onPress={logout} />
    <P small color={t.text2} style={{ marginTop: 18, textAlign: 'center' }}>PrintFlow mobile 1.0.0</P></Screen>;
}
