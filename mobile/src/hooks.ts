import { useCallback, useEffect, useState } from 'react';
import { get, page, errorText } from './api';

/** GET a list (array or Spring page) with pull-to-refresh state and a French error text. */
export function useList(url: string, query?: Record<string, any>, every?: number) {
  const [rows, setRows] = useState<any[] | null>(null); const [err, setErr] = useState(''); const [ref, setRef] = useState(false);
  const key = JSON.stringify(query ?? {});
  const load = useCallback(async () => { setRef(true); try { setRows(page(await get(url, query))); setErr(''); } catch (e) { setErr(errorText(e)); } finally { setRef(false); } }, [url, key]);
  useEffect(() => { load(); if (!every) return; const id = setInterval(load, every); return () => clearInterval(id); }, [load, every]);
  return { rows, err, ref, load, setErr };
}
