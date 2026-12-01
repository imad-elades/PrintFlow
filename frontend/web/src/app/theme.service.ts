import { Injectable, signal } from '@angular/core';

export type ThemeMode = 'system' | 'light' | 'dark';

/** Clair / sombre / système. The choice is kept in localStorage; "système" follows the OS setting (prefers-color-scheme). */
@Injectable({ providedIn: 'root' })
export class ThemeService {
  mode = signal<ThemeMode>('system');
  constructor() {
    let saved: string | null = null;
    try { saved = localStorage.getItem('pf_theme'); } catch { /* storage blocked */ }
    this.set(saved === 'light' || saved === 'dark' ? saved : 'system');
  }
  set(m: ThemeMode) {
    this.mode.set(m);
    const el = document.documentElement;
    if (m === 'system') el.removeAttribute('data-theme'); else el.setAttribute('data-theme', m);
    try { localStorage.setItem('pf_theme', m); } catch { /* ignore */ }
  }
}
