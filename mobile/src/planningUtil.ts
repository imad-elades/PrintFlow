/** "2026-12-08 09:00" (local time) -> epoch ms, or null when it is not a valid date/time. */
export function parseWhen(s: string): number | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})[ T](\d{2}):(\d{2})$/.exec(s.trim()); if (!m) return null;
  const [y, mo, d, h, mi] = m.slice(1).map(Number); const dt = new Date(y, mo - 1, d, h, mi);
  if (dt.getFullYear() !== y || dt.getMonth() !== mo - 1 || dt.getDate() !== d || h > 23 || mi > 59) return null; return dt.getTime();
}
