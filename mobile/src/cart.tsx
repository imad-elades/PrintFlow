import React, { createContext, useContext, useEffect, useState } from 'react';
import AsyncStorage from '@react-native-async-storage/async-storage';
import { CartLine } from './domain';
const KEY = 'pf_cart';
const Ctx = createContext<{ lines: CartLine[]; add(l: CartLine[]): void; remove(i: number): void; clear(): void }>(null as any);
export const useCart = () => useContext(Ctx);
export function CartProvider({ children }: { children: React.ReactNode }) {
  const [lines, setLines] = useState<CartLine[]>([]);
  useEffect(() => { AsyncStorage.getItem(KEY).then(v => { if (v) try { setLines(JSON.parse(v)); } catch { /* corrupt cart is dropped */ } }); }, []);
  const set = (l: CartLine[]) => { setLines(l); AsyncStorage.setItem(KEY, JSON.stringify(l)); };
  return <Ctx.Provider value={{ lines, add: l => set([...lines, ...l]), remove: i => set(lines.filter((_, j) => j !== i)), clear: () => set([]) }}>{children}</Ctx.Provider>;
}
