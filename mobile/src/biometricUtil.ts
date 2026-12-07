/** Pure logic of the biometric app lock. Biometrics only UNLOCK the screen: the session tokens stay in the secure store, untouched. */
export const BIO_PREFIX = 'pf_bio_enabled:';
export const DEFAULT_GRACE_MS = 30_000;

export const BIO_PREFIX_SAFE = 'pf_bio_enabled.';
/** expo-secure-store only accepts keys made of letters, digits, '.', '-' and '_' (a ':' makes it THROW). */
export const bioKey = (username: string) => BIO_PREFIX_SAFE + (username || '').toLowerCase().replace(/[^a-z0-9._-]/g, '_');
export const isValidSecureStoreKey = (k: string) => /^[A-Za-z0-9._-]+$/.test(k);

export type LockDecision = 'unlocked' | 'prompt' | 'disable';
/** What the gate does at launch / return from background. Never leaves the user without a way out:
 *  lock disabled -> unlocked; biometrics enabled but unusable (no sensor, nothing enrolled, storage/sensor error) -> the lock is switched off (fail open, the session is already authenticated); otherwise prompt. */
export function lockDecision(p: { enabled: boolean; support: BioSupport | null; error?: boolean }): LockDecision {
  if (!p.enabled) return 'unlocked';
  if (p.error || !p.support || !p.support.available) return 'disable';
  return 'prompt';
}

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
