import { API_URL } from './config';
import { getToken } from './auth';

export async function api<T = any>(path: string, method = 'GET', body?: unknown): Promise<T> {
  const token = await getToken();
  const res = await fetch(API_URL + path, {
    method, headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` }, body: body ? JSON.stringify(body) : undefined,
  });
  if (!res.ok) { let m = res.statusText; try { m = (await res.json()).message ?? m; } catch {} throw new Error(`${res.status} ${m}`); }
  return res.status === 204 ? (undefined as T) : res.json();
}
