export interface Profile { username: string; displayName?: string | null; phone?: string | null; jobTitle?: string | null; contactEmail?: string | null; hasPhoto: boolean; updatedAt?: string; roles?: string[] }
export interface ProfileForm { displayName: string; phone: string; jobTitle: string; contactEmail: string }

export const toForm = (p: Partial<Profile> | null | undefined): ProfileForm =>
  ({ displayName: p?.displayName ?? '', phone: p?.phone ?? '', jobTitle: p?.jobTitle ?? '', contactEmail: p?.contactEmail ?? '' });

/** Same rules as the server (ProfileController); the server stays the authority. Returns field -> message. */
export function validateProfile(f: ProfileForm): Record<string, string> {
  const e: Record<string, string> = {};
  if (f.displayName.length > 120) e.displayName = '120 caractères maximum.';
  if (f.jobTitle.length > 120) e.jobTitle = '120 caractères maximum.';
  if (f.phone && (f.phone.length > 40 || !/^[0-9+()\-. ]*$/.test(f.phone))) e.phone = 'Numéro invalide (chiffres, +, espaces, tirets).';
  if (f.contactEmail && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(f.contactEmail)) e.contactEmail = 'E-mail invalide.';
  return e;
}
export const initials = (p: Pick<Profile, 'displayName' | 'username'>): string => {
  const src = (p.displayName || p.username || '?').trim().split(/\s+/).slice(0, 2);
  return src.map(w => w[0]?.toUpperCase() ?? '').join('') || '?';
};
export const photoUrl = (apiUrl: string, p: Pick<Profile, 'hasPhoto' | 'updatedAt'>): string | null =>
  p.hasPhoto ? `${apiUrl}/api/profile/me/photo?v=${encodeURIComponent(p.updatedAt ?? '')}` : null;
