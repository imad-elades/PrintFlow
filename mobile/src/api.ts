import { API_URL, CONFIG_ERROR } from './config';

export class ApiError extends Error { constructor(public status: number, message: string, public body?: any) { super(message); } }
let tokenGetter: () => Promise<string | null> = async () => null;
let onUnauthorized: () => void = () => {};
export const bindAuth = (g: () => Promise<string | null>, u: () => void) => { tokenGetter = g; onUnauthorized = u; };

export function errorText(e: any): string {
  if (e instanceof ApiError) {
    if (e.status === 403) return 'Accès refusé : votre rôle ne permet pas cette action.';
    if (e.status === 401) return 'Session expirée. Reconnectez-vous.';
    if (e.status === 404) return e.body?.detail ?? 'Introuvable.';
    if (e.body?.errors) return Object.entries(e.body.errors).map(([k, v]) => `${k}: ${v}`).join(' | ');
    return e.body?.detail ?? e.message;
  }
  return 'Connexion au serveur impossible. Vérifiez votre réseau.';
}

export async function api<T = any>(method: 'GET' | 'POST' | 'PUT' | 'DELETE', path: string, body?: any, query?: Record<string, any>): Promise<T> {
  if (!API_URL) throw new ApiError(0, CONFIG_ERROR ?? 'EXPO_PUBLIC_API_URL non configurée.');
  const token = await tokenGetter();
  const qs = query ? '?' + Object.entries(query).filter(([, v]) => v !== undefined && v !== null && v !== '').map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(String(v))}`).join('&') : '';
  let res: Response;
  try {
    res = await fetch(API_URL + path + qs, { method, headers: { Accept: 'application/json', ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}), ...(token ? { Authorization: `Bearer ${token}` } : {}) }, body: body !== undefined ? JSON.stringify(body) : undefined });
  } catch { throw new ApiError(0, 'Connexion au serveur impossible.'); }
  if (res.status === 401) onUnauthorized();
  const text = await res.text(); let data: any = null; try { data = text ? JSON.parse(text) : null; } catch { data = null; }
  if (!res.ok) throw new ApiError(res.status, data?.detail ?? data?.title ?? `Erreur ${res.status}`, data);
  return data as T;
}
export const get = <T = any>(p: string, q?: Record<string, any>) => api<T>('GET', p, undefined, q);
export const post = <T = any>(p: string, b: any = {}) => api<T>('POST', p, b);
export const page = (r: any): any[] => (Array.isArray(r) ? r : r?.content ?? []);

/** Multipart upload (profile photo). No JSON content type: fetch sets the multipart boundary itself. */
export async function upload<T = any>(method: 'PUT' | 'POST', path: string, form: FormData): Promise<T> {
  if (!API_URL) throw new ApiError(0, CONFIG_ERROR ?? 'EXPO_PUBLIC_API_URL non configurée.');
  const token = await tokenGetter(); let res: Response;
  try { res = await fetch(API_URL + path, { method, headers: { Accept: 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) }, body: form }); }
  catch { throw new ApiError(0, 'Connexion au serveur impossible.'); }
  if (res.status === 401) onUnauthorized();
  const text = await res.text(); let data: any = null; try { data = text ? JSON.parse(text) : null; } catch { data = null; }
  if (!res.ok) throw new ApiError(res.status, data?.detail ?? data?.message ?? `Erreur ${res.status}`, data);
  return data as T;
}
