import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpInterceptorFn, HttpParams } from '@angular/common/http';
import { AuthService } from './auth.service';

/** Adds the Keycloak access token to every API call (same API for Web and Mobile). */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const t = inject(AuthService).token;
  return next(t && req.url.startsWith('/api') ? req.clone({ setHeaders: { Authorization: `Bearer ${t}` } }) : req);
};

export function errorText(e: any): string {
  const b = e?.error;
  if (e?.status === 403) return 'Accès refusé (403) : votre rôle ne permet pas cette action.';
  if (e?.status === 401) return 'Session expirée (401). Reconnectez-vous.';
  if (b?.errors) return Object.entries(b.errors).map(([k, v]) => `${k}: ${v}`).join(' | ');
  return b?.detail ?? e?.message ?? 'Erreur inconnue';
}

@Injectable({ providedIn: 'root' })
export class ApiService {
  private http = inject(HttpClient);
  get<T = any>(url: string, params: Record<string, any> = {}) {
    let p = new HttpParams();
    Object.entries(params).forEach(([k, v]) => { if (v !== undefined && v !== null && v !== '') p = p.set(k, String(v)); });
    return this.http.get<T>(url, { params: p });
  }
  post<T = any>(url: string, body: any = null) { return this.http.post<T>(url, body); }
  put<T = any>(url: string, body: any = null) { return this.http.put<T>(url, body); }
  delete(url: string) { return this.http.delete(url); }
}
