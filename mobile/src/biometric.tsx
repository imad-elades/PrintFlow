import React, { useCallback, useEffect, useRef, useState } from 'react';
import { AppState, StyleSheet, View } from 'react-native';
import * as LocalAuthentication from 'expo-local-authentication';
import { Button, H1, P } from './ui';
import { useTheme } from './theme';
import { useAuth } from './auth';
import { storage } from './storage';
import { Platform } from 'react-native';
import { bioKey, bioSupport, BioSupport, lockDecision, shouldLock } from './biometricUtil';

export async function getBioSupport(): Promise<BioSupport> {
  if (Platform.OS === 'web') return { available: false, reason: 'no-hardware' };
  try { return bioSupport(await LocalAuthentication.hasHardwareAsync(), await LocalAuthentication.isEnrolledAsync()); }
  catch { return { available: false, reason: 'no-hardware' }; }
}
export async function promptBio(message = 'Déverrouiller PrintFlow'): Promise<boolean> {
  const r = await LocalAuthentication.authenticateAsync({ promptMessage: message, cancelLabel: 'Annuler' });
  return r.success;
}
/** Never throws: an unreadable setting counts as "lock off" (and the caller can tell via ok=false). */
export async function readBioEnabled(u: string): Promise<{ enabled: boolean; ok: boolean }> {
  try { return { enabled: (await storage.get(bioKey(u))) === '1', ok: true }; } catch { return { enabled: false, ok: false }; }
}
export const isBioEnabled = async (u: string) => (await readBioEnabled(u)).enabled;
/** Turning it on requires one successful biometric check first. */
export async function setBioEnabled(u: string, on: boolean): Promise<boolean> {
  try {
    if (on) { if (!(await promptBio('Activer le déverrouillage biométrique'))) return false; await storage.set(bioKey(u), '1'); return true; }
    await storage.del(bioKey(u)); return true;
  } catch { return false; }
}
async function clearBio(u: string) { try { await storage.del(bioKey(u)); } catch { /* nothing to clear */ } }

/** Covers the app with an opaque lock screen on cold start and after >30 s in the background. No token is read or changed here.
 *  The two buttons ("Déverrouiller", "Se déconnecter") are ALWAYS visible while the screen is up, and every failure path ends with the app usable. */
export function BiometricGate({ children }: { children: React.ReactNode }) {
  const { username, logout } = useAuth(); const t = useTheme();
  const [cover, setCover] = useState(!!username); const [note, setNote] = useState('');
  const bgAt = useRef<number | null>(null); const busy = useRef(false);

  const unlock = useCallback(async () => {
    if (busy.current) return; busy.current = true; setNote('');
    try { if (await promptBio()) setCover(false); else setNote('Déverrouillage annulé ou refusé. Réessayez ou déconnectez-vous.'); }
    catch { if (username) await clearBio(username); setCover(false); /* sensor error: lock switched off, session untouched */ }
    finally { busy.current = false; }
  }, [username]);

  const evaluate = useCallback(async () => {
    if (!username) { setCover(false); return; }
    setCover(true);
    const { enabled, ok } = await readBioEnabled(username);
    const support = enabled ? await getBioSupport() : null;
    const d = lockDecision({ enabled, support, error: !ok });
    if (d === 'unlocked') { setCover(false); return; }
    if (d === 'disable') { await clearBio(username); setCover(false); return; }
    unlock();
  }, [username, unlock]);

  useEffect(() => { evaluate(); }, [evaluate]);
  useEffect(() => {
    const sub = AppState.addEventListener('change', async s => {
      if (s === 'background' || s === 'inactive') { if (bgAt.current === null) bgAt.current = Date.now(); return; }
      const was = bgAt.current; bgAt.current = null;
      if (s !== 'active' || !username) return;
      const { enabled } = await readBioEnabled(username);
      if (shouldLock({ enabled, backgroundedAt: was, now: Date.now() })) evaluate();
    });
    return () => sub.remove();
  }, [username, evaluate]);

  return <View style={{ flex: 1 }}>{children}
    {cover && <View accessibilityViewIsModal style={[StyleSheet.absoluteFill, { backgroundColor: t.bg, alignItems: 'center', justifyContent: 'center', padding: 24 }]}>
      <H1>PrintFlow</H1><P color={t.text2} style={{ marginBottom: 20, textAlign: 'center' }}>Application verrouillée</P>
      {note ? <P small color={t.text2} style={{ marginBottom: 12, textAlign: 'center' }}>{note}</P> : null}
      <Button label="Déverrouiller" onPress={unlock} /><View style={{ height: 10 }} /><Button label="Se déconnecter" kind="ghost" onPress={logout} />
    </View>}</View>;
}
