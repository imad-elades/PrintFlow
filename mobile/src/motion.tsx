import React, { useEffect, useRef, useState } from 'react';
import { AccessibilityInfo, Animated, Easing, StyleProp, View, ViewStyle } from 'react-native';
import { useIsFocused } from '@react-navigation/native';
import { useTheme } from './theme';

/** True when the phone asks for reduced motion: every animation then jumps to its final state. */
export function useReduceMotion(): boolean {
  const [r, setR] = useState(false);
  useEffect(() => {
    let on = true;
    AccessibilityInfo.isReduceMotionEnabled().then(v => { if (on) setR(!!v); }).catch(() => {});
    const sub = AccessibilityInfo.addEventListener?.('reduceMotionChanged', v => setR(!!v));
    return () => { on = false; (sub as any)?.remove?.(); };
  }, []);
  return r;
}

/** One quiet entrance per block: short fade and a few pixels of lift. */
export function Reveal({ children, order = 0, style }: { children: React.ReactNode; order?: number; style?: StyleProp<ViewStyle> }) {
  const reduce = useReduceMotion(); const v = useRef(new Animated.Value(0)).current;
  useEffect(() => {
    if (reduce) { v.setValue(1); return; }
    const a = Animated.timing(v, { toValue: 1, duration: 360, delay: Math.min(order, 4) * 90, easing: Easing.out(Easing.cubic), useNativeDriver: true }); a.start(); return () => a.stop();
  }, [reduce, v, order]);
  return <Animated.View style={[{ opacity: v, transform: [{ translateY: v.interpolate({ inputRange: [0, 1], outputRange: [8, 0] }) }] }, style]}>{children}</Animated.View>;
}

/** Fades a tab screen in when it gets focus (bottom-tabs v6 has no transition of its own). */
export function ScreenFade({ children }: { children: React.ReactNode }) {
  const focused = useIsFocused(); const reduce = useReduceMotion(); const v = useRef(new Animated.Value(0)).current;
  useEffect(() => {
    if (!focused) return;
    if (reduce) { v.setValue(1); return; }
    v.setValue(0); const a = Animated.timing(v, { toValue: 1, duration: 220, easing: Easing.out(Easing.quad), useNativeDriver: true }); a.start(); return () => a.stop();
  }, [focused, reduce, v]);
  return <Animated.View style={{ flex: 1, opacity: v }}>{children}</Animated.View>;
}
export const withScreenFade = <P extends object>(C: React.ComponentType<P>): React.ComponentType<P> => {
  const W = (p: P) => <ScreenFade><C {...p} /></ScreenFade>; W.displayName = `Fade(${C.displayName || C.name || 'Screen'})`; return W;
};

/** 0 -> 1 progress value, plays once when mounted (ring, flow bar). Final state at once with reduced motion. */
export function useGrow(duration = 900, delay = 150): Animated.Value {
  const reduce = useReduceMotion(); const v = useRef(new Animated.Value(0)).current;
  useEffect(() => {
    if (reduce) { v.setValue(1); return; }
    const a = Animated.timing(v, { toValue: 1, duration, delay, easing: Easing.out(Easing.cubic), useNativeDriver: false }); a.start(); return () => a.stop();
  }, [reduce, v, duration, delay]);
  return v;
}

/** Slow pulse of a status dot: it only moves when the machine is actually running. */
export function LiveDot({ color, pulse, size = 10 }: { color: string; pulse: boolean; size?: number }) {
  const reduce = useReduceMotion(); const v = useRef(new Animated.Value(0)).current;
  useEffect(() => {
    if (!pulse || reduce) { v.setValue(0); return; }
    const loop = Animated.loop(Animated.timing(v, { toValue: 1, duration: 1800, easing: Easing.out(Easing.quad), useNativeDriver: true })); loop.start(); return () => loop.stop();
  }, [pulse, reduce, v]);
  return <View style={{ width: size * 2.4, height: size * 2.4, alignItems: 'center', justifyContent: 'center' }}>
    {pulse && !reduce && <Animated.View style={{ position: 'absolute', width: size, height: size, borderRadius: size, backgroundColor: color, opacity: v.interpolate({ inputRange: [0, 1], outputRange: [0.35, 0] }), transform: [{ scale: v.interpolate({ inputRange: [0, 1], outputRange: [1, 2.4] }) }] }} />}
    <View style={{ width: size, height: size, borderRadius: size, backgroundColor: color }} /></View>;
}

/** Placeholder block while the dashboard loads. */
export function Skeleton({ height = 70, style }: { height?: number; style?: StyleProp<ViewStyle> }) {
  const t = useTheme(); const reduce = useReduceMotion(); const v = useRef(new Animated.Value(0.5)).current;
  useEffect(() => {
    if (reduce) return;
    const loop = Animated.loop(Animated.sequence([Animated.timing(v, { toValue: 1, duration: 800, useNativeDriver: true }), Animated.timing(v, { toValue: 0.5, duration: 800, useNativeDriver: true })])); loop.start(); return () => loop.stop();
  }, [reduce, v]);
  return <Animated.View style={[{ height, borderRadius: 6, backgroundColor: t.surface2, opacity: v }, style]} />;
}
