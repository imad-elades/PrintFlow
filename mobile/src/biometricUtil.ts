/** Pure logic of the biometric app lock. Biometrics only UNLOCK the screen: the session tokens stay in the secure store, untouched. */
export const BIO_PREFIX = 'pf_bio_enabled:';
export const DEFAULT_GRACE_MS = 30_000;

export const bioKey = (username: string) => BIO_PREFIX + (username || '').toLowerCase();

export function shouldLock(p: { enabled: boolean; backgroundedAt: number | null; now: number; graceMs?: number }): boolean {
  if (!p.enabled) return false;
  if (p.backgroundedAt === null) return false;
  return p.now - p.backgroundedAt >= (p.graceMs ?? DEFAULT_GRACE_MS);
}

export type BioSupport = { available: boolean; reason: '' | 'no-hardware' | 'not-enrolled' };
export function bioSupport(hasHardware: boolean, enrolled: boolean): BioSupport {
  if (!hasHardware) return { available: false, reason: 'no-hardware' };
  if (!enrolled) return { available: false, reason: 'not-enrolled' };
  return { available: true, reason: '' };
}

export function bioSupportMessage(s: BioSupport): string {
  if (s.reason === 'no-hardware') return "Cet appareil n'a pas de capteur biométrique.";
  if (s.reason === 'not-enrolled') return "Aucune empreinte ou visage enregistré dans les réglages du téléphone.";
  return '';
}
