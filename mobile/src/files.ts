import { Platform } from 'react-native';
import * as FileSystem from 'expo-file-system';
import * as Sharing from 'expo-sharing';
import { API_URL } from './config';
import { mimeOf } from './roles';
import { ApiError } from './api';

/** Downloads a protected document with the bearer token, then opens the system share sheet (native) or a browser download (web). */
export async function downloadAndShare(path: string, file: string, token: string): Promise<void> {
  if (Platform.OS === 'web') {
    const r = await fetch(API_URL + path, { headers: { Authorization: `Bearer ${token}` } });
    if (!r.ok) throw new ApiError(r.status, `Erreur ${r.status}`);
    const url = URL.createObjectURL(await r.blob()); const a = document.createElement('a'); a.href = url; a.download = file; a.click(); URL.revokeObjectURL(url); return;
  }
  const dest = (FileSystem.cacheDirectory ?? '') + file;
  const res = await FileSystem.downloadAsync(API_URL + path, dest, { headers: { Authorization: `Bearer ${token}` } });
  if (res.status !== 200) { await FileSystem.deleteAsync(dest, { idempotent: true }); throw new ApiError(res.status, `Erreur ${res.status}`); }
  if (await Sharing.isAvailableAsync()) await Sharing.shareAsync(res.uri, { mimeType: mimeOf(file), dialogTitle: file });
}
