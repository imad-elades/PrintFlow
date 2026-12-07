import React, { useCallback, useEffect, useRef, useState } from 'react';
import { AppState, StyleSheet, View } from 'react-native';
import * as LocalAuthentication from 'expo-local-authentication';
import { Button, H1, P } from './ui';
import { useTheme } from './theme';
import { useAuth } from './auth';
import { storage } from './storage';
import { Platform } from 'react-native';
import { bioKey, bioSupport, BioSupport, shouldLock } from './biometricUtil';

export async function getBioSupport(): Promise<BioSupport> {
  if (Platform.OS === 'web') return { available: false, reason: 'no-hardware' };
  return bioSupport(await LocalAuthentication.hasHardwareAsync(), await LocalAuthentication.isEnrolledAsync());
}
export async function promptBio(message = 'Déverrouiller PrintFlow'): Promise<boolean> {
  const r = await LocalAuthentication.authenticateAsync({ promptMessage: message, cancelLabel: 'Annuler' });
  return r.success;
}
export const isBioEnabled = async (u: string) => (await storage.get(bioKey(u))) === '1';
/** Turning it on requires one successful biometric check first. */
export async function setBioEnabled(u: string, on: boolean): Promise<boolean> {
  if (on) { if (!(await promptBio('Activer le déverrouillage biométrique'))) return false; await storage.set(bioKey(u), '1'); return true; }
  await storage.del(bioKey(u)); return true;
}

/** Covers the app with an opaque lock screen on cold start and after >30 s in the background. No token is read or changed here. */
export function BiometricGate({ children }: { children: React.ReactNode }) {
  const { username, logout } = useAuth(); const t = useTheme();
  const [locked, setLocked] = useState(true); const [checked, setChecked] = useState(false);
  const bgAt = useRef<number | null>(null); const busy = useRef(false);

  const unlock = useCallback(async () => {
    if (busy.current) return; busy.current = true;
    try { if (await promptBio()) setLocked(false); } catch { /* sensor error: stay locked, user can retry or sign out */ } finally { busy.current = false; }
  }, []);

  useEffect(() => { (async () => { const on = !!username && (await isBioEnabled(username)); setLocked(on); setChecked(true); if (on) unlock(); })(); }, [username, unlock]);
  useEffect(() => {
    const sub = AppState.addEventListener('change', async s => {
      if (s === 'background' || s === 'inactive') { if (bgAt.current === null) bgAt.current = Date.now(); return; }
      const was = bgAt.current; bgAt.current = null;
      if (s === 'active' && shouldLock({ enabled: !!username && (await isBioEnabled(username)), backgroundedAt: was, now: Date.now() })) { setLocked(true); unlock(); }
    });
    return () => sub.remove();
  }, [username, unlock]);

  return <View style={{ flex: 1 }}>{children}
    {(locked || !checked) && <View accessibilityViewIsModal style={[StyleSheet.absoluteFill, { backgroundColor: t.bg, alignItems: 'center', justifyContent: 'center', padding: 24 }]}>
      <H1>PrintFlow</H1><P color={t.text2} style={{ marginBottom: 20, textAlign: 'center' }}>Application verrouillée</P>
      {checked && <><Button label="Déverrouiller" onPress={unlock} /><View style={{ height: 10 }} /><Button label="Se déconnecter" kind="ghost" onPress={logout} /></>}
    </View>}</View>;
}
