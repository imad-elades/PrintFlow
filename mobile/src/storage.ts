import { Platform } from 'react-native';
import * as SecureStore from 'expo-secure-store';

/** Secure storage on devices (Keychain / Keystore); localStorage on web (development preview only). */
export const storage = {
  async get(k: string): Promise<string | null> {
    if (Platform.OS === 'web') return typeof localStorage === 'undefined' ? null : localStorage.getItem(k);
    return SecureStore.getItemAsync(k);
  },
  async set(k: string, v: string): Promise<void> {
    if (Platform.OS === 'web') { localStorage.setItem(k, v); return; }
    await SecureStore.setItemAsync(k, v);
  },
  async del(k: string): Promise<void> {
    if (Platform.OS === 'web') { localStorage.removeItem(k); return; }
    await SecureStore.deleteItemAsync(k);
  },
};
