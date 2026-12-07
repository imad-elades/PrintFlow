import { bioKey, bioSupport, isValidSecureStoreKey, lockDecision, shouldLock } from '../src/biometricUtil';
import { initials, photoUrl, toForm, validateProfile } from '../src/profileUtil';

describe('biometric lock policy', () => {
  test('never locks when disabled or never backgrounded', () => {
    expect(shouldLock({ enabled: false, backgroundedAt: 0, now: 999999 })).toBe(false);
    expect(shouldLock({ enabled: true, backgroundedAt: null, now: 999999 })).toBe(false);
  });
  test('locks only after the grace period', () => {
    expect(shouldLock({ enabled: true, backgroundedAt: 1000, now: 20000 })).toBe(false);
    expect(shouldLock({ enabled: true, backgroundedAt: 1000, now: 31000 })).toBe(true);
    expect(shouldLock({ enabled: true, backgroundedAt: 1000, now: 3000, graceMs: 1000 })).toBe(true);
  });
  test('setting key is per user, case-insensitive', () => { expect(bioKey('Karim')).toBe(bioKey('karim')); expect(bioKey('a')).not.toBe(bioKey('b')); });
  test('support states', () => {
    expect(bioSupport(false, false).reason).toBe('no-hardware');
    expect(bioSupport(true, false).reason).toBe('not-enrolled');
    expect(bioSupport(true, true).available).toBe(true);
  });
});

describe('profile helpers', () => {
  test('validation mirrors server rules', () => {
    expect(validateProfile(toForm({ phone: '+212 6 12-34', contactEmail: 'a@b.co' }))).toEqual({});
    expect(validateProfile({ displayName: '', phone: 'abc<script>', jobTitle: '', contactEmail: 'nope' })).toEqual({ phone: expect.any(String), contactEmail: expect.any(String) });
    expect(validateProfile({ displayName: 'x'.repeat(121), phone: '', jobTitle: '', contactEmail: '' }).displayName).toBeDefined();
  });
  test('initials and photo url', () => {
    expect(initials({ displayName: 'Karim Benali', username: 'k' })).toBe('KB');
    expect(initials({ displayName: null, username: 'magasinier' })).toBe('M');
    expect(photoUrl('http://x', { hasPhoto: false })).toBeNull();
    expect(photoUrl('http://x', { hasPhoto: true, updatedAt: '2026-01-01T00:00:00Z' })).toBe('http://x/api/profile/me/photo?v=2026-01-01T00%3A00%3A00Z');
  });
});

describe('lock can never trap the user (bug: stuck on the lock screen)', () => {
  test('the SecureStore key is always valid (a ":" made SecureStore throw and froze the gate)', () => {
    for (const u of ['karim', 'Karim.B', 'a@b.com', 'sté phane', 'x:y', '', 'مستخدم']) expect(isValidSecureStoreKey(bioKey(u))).toBe(true);
    expect(isValidSecureStoreKey('pf_bio_enabled:karim')).toBe(false);
  });
  test('lock off -> unlocked', () => expect(lockDecision({ enabled: false, support: null })).toBe('unlocked'));
  test('enabled but no sensor / nothing enrolled -> lock switched off, not stuck', () => {
    expect(lockDecision({ enabled: true, support: bioSupport(false, false) })).toBe('disable');
    expect(lockDecision({ enabled: true, support: bioSupport(true, false) })).toBe('disable');
    expect(lockDecision({ enabled: true, support: null })).toBe('disable');
  });
  test('storage/sensor error -> disable (fail open)', () => expect(lockDecision({ enabled: true, support: bioSupport(true, true), error: true })).toBe('disable'));
  test('enabled and usable -> prompt', () => expect(lockDecision({ enabled: true, support: bioSupport(true, true) })).toBe('prompt'));
});
