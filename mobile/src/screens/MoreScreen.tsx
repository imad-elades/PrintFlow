import React from 'react';
import { Ionicons } from '@expo/vector-icons';
import { Screen, H1, Sub, Card, P } from '../ui';
import { MODULES, Mod } from '../roles';
import { useTheme } from '../theme';
import { View } from 'react-native';

/** "Plus" tab: modules of the user's roles that do not fit in the bottom bar, plus the profile. */
export function MoreScreen({ more, open }: { more: Mod[]; open: (m: Mod | 'PROFILE') => void }) {
  const t = useTheme();
  const row = (k: Mod | 'PROFILE', label: string, icon: string) => <Card key={k} onPress={() => open(k)}><View style={{ flexDirection: 'row', alignItems: 'center', gap: 12 }}><Ionicons name={icon as any} size={22} color={t.accent} /><P bold>{label}</P></View></Card>;
  return <Screen><H1>Plus</H1><Sub>Tous vos modules.</Sub>{more.map(m => row(m, MODULES[m].label, MODULES[m].icon))}{row('PROFILE', 'Profil et sécurité', 'person-circle-outline')}</Screen>;
}
