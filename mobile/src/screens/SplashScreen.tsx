import React, { useEffect, useRef, useState } from 'react';
import { AccessibilityInfo, Animated, Easing, StyleSheet, Text, View } from 'react-native';
import Svg, { Path, Rect } from 'react-native-svg';
import { useTheme } from '../theme';

interface SplashScreenProps {
  ready: boolean;
  onFinish: () => void;
}

const STEPS = [
  'Initialisation de l’atelier…',
  'Connexion au jumeau numérique…',
  'Vérification de session…',
] as const;

/** Branded animated launch screen matching PrintFlow's editorial copper & warm-paper palette. */
export default function SplashScreen({ ready, onFinish }: SplashScreenProps) {
  const t = useTheme();
  const [stepIdx, setStepIdx] = useState(0);
  const [minElapsed, setMinElapsed] = useState(false);

  const containerOpacity = useRef(new Animated.Value(1)).current;
  const badgeScale = useRef(new Animated.Value(0.82)).current;
  const badgeOpacity = useRef(new Animated.Value(0)).current;
  const textY = useRef(new Animated.Value(18)).current;
  const textOpacity = useRef(new Animated.Value(0)).current;
  const ringScale = useRef(new Animated.Value(1)).current;
  const ringOpacity = useRef(new Animated.Value(0.5)).current;
  const ring2Scale = useRef(new Animated.Value(1)).current;
  const ring2Opacity = useRef(new Animated.Value(0.35)).current;
  const barProgress = useRef(new Animated.Value(0.08)).current;
  const exiting = useRef(false);

  useEffect(() => {
    let mounted = true;
    let pulseLoop: Animated.CompositeAnimation | null = null;
    let rippleLoop: Animated.CompositeAnimation | null = null;

    AccessibilityInfo.isReduceMotionEnabled()
      .then((reduced) => {
        if (!mounted) return;
        if (reduced) {
          badgeScale.setValue(1);
          badgeOpacity.setValue(1);
          textY.setValue(0);
          textOpacity.setValue(1);
          barProgress.setValue(1);
          return;
        }

        Animated.sequence([
          Animated.parallel([
            Animated.spring(badgeScale, { toValue: 1, friction: 6, tension: 75, useNativeDriver: true }),
            Animated.timing(badgeOpacity, { toValue: 1, duration: 420, easing: Easing.out(Easing.cubic), useNativeDriver: true }),
          ]),
          Animated.parallel([
            Animated.timing(textY, { toValue: 0, duration: 480, easing: Easing.out(Easing.cubic), useNativeDriver: true }),
            Animated.timing(textOpacity, { toValue: 1, duration: 440, easing: Easing.out(Easing.cubic), useNativeDriver: true }),
          ]),
        ]).start();

        Animated.timing(barProgress, {
          toValue: 1,
          duration: 1250,
          easing: Easing.inOut(Easing.cubic),
          useNativeDriver: true,
        }).start();

        pulseLoop = Animated.loop(
          Animated.parallel([
            Animated.timing(ringScale, { toValue: 1.55, duration: 1500, easing: Easing.out(Easing.quad), useNativeDriver: true }),
            Animated.timing(ringOpacity, { toValue: 0, duration: 1500, easing: Easing.out(Easing.quad), useNativeDriver: true }),
          ]),
        );
        rippleLoop = Animated.loop(
          Animated.sequence([
            Animated.delay(500),
            Animated.parallel([
              Animated.timing(ring2Scale, { toValue: 1.8, duration: 1500, easing: Easing.out(Easing.quad), useNativeDriver: true }),
              Animated.timing(ring2Opacity, { toValue: 0, duration: 1500, easing: Easing.out(Easing.quad), useNativeDriver: true }),
            ]),
          ]),
        );
        pulseLoop.start();
        rippleLoop.start();
      })
      .catch(() => {});

    const s1 = setTimeout(() => mounted && setStepIdx(1), 450);
    const s2 = setTimeout(() => mounted && setStepIdx(2), 900);
    const minTimer = setTimeout(() => mounted && setMinElapsed(true), 1450);

    return () => {
      mounted = false;
      clearTimeout(s1);
      clearTimeout(s2);
      clearTimeout(minTimer);
      pulseLoop?.stop();
      rippleLoop?.stop();
    };
  }, [badgeOpacity, badgeScale, barProgress, ring2Opacity, ring2Scale, ringOpacity, ringScale, textOpacity, textY]);

  useEffect(() => {
    if (!ready || !minElapsed || exiting.current) return;
    exiting.current = true;
    Animated.timing(containerOpacity, {
      toValue: 0,
      duration: 280,
      easing: Easing.inOut(Easing.ease),
      useNativeDriver: true,
    }).start(() => onFinish());
  }, [ready, minElapsed, containerOpacity, onFinish]);

  return (
    <Animated.View
      accessibilityLabel="Chargement de PrintFlow"
      style={[styles.root, { backgroundColor: t.bg, opacity: containerOpacity }]}
    >
      {/* Subtle architectural grid accents */}
      <View style={[styles.topBand, { borderBottomColor: t.line }]}>
        <Text style={[styles.eyebrow, { color: t.accent }]}>IMPRESSION TEXTILE · ATELIER CONNECTÉ</Text>
      </View>

      <View style={styles.center}>
        <View style={styles.emblemWrap}>
          <Animated.View
            style={[
              styles.halo,
              { borderColor: t.accent, opacity: ringOpacity, transform: [{ scale: ringScale }] },
            ]}
          />
          <Animated.View
            style={[
              styles.halo,
              { borderColor: t.accent, opacity: ring2Opacity, transform: [{ scale: ring2Scale }] },
            ]}
          />
          <Animated.View
            style={[
              styles.badge,
              {
                backgroundColor: t.surface,
                borderColor: t.line,
                shadowColor: t.accent,
                opacity: badgeOpacity,
                transform: [{ scale: badgeScale }],
              },
            ]}
          >
            <Svg width={44} height={44} viewBox="0 0 24 24" fill="none">
              <Rect x={4} y={3} width={16} height={7} rx={1.5} stroke={t.accent} strokeWidth={1.7} strokeLinecap="round" strokeLinejoin="round" />
              <Path d="M7 10v4h10v-4" stroke={t.ink} strokeWidth={1.7} strokeLinecap="round" strokeLinejoin="round" />
              <Rect x={7} y={14} width={10} height={7} rx={1} stroke={t.accent} strokeWidth={1.7} strokeLinecap="round" strokeLinejoin="round" />
            </Svg>
          </Animated.View>
        </View>

        <Animated.View style={{ alignItems: 'center', opacity: textOpacity, transform: [{ translateY: textY }] }}>
          <Text style={[styles.brand, { color: t.ink }]}>PrintFlow</Text>
          <Text style={[styles.tagline, { color: t.text2 }]}>
            Votre marque sur chaque textile.
          </Text>
        </Animated.View>
      </View>

      <View style={styles.footer}>
        <View style={[styles.track, { backgroundColor: t.surface2, borderColor: t.line }]}>
          <Animated.View
            style={[
              styles.fill,
              {
                backgroundColor: t.accent,
                transform: [
                  { translateX: -90 },
                  { scaleX: barProgress },
                  { translateX: 90 },
                ],
              },
            ]}
          />
        </View>
        <Text style={[styles.status, { color: t.text2 }]}>{STEPS[stepIdx]}</Text>
        <Text style={[styles.version, { color: t.text2 }]}>DTF · SÉCHAGE · PRESSE · TEMPS RÉEL</Text>
      </View>
    </Animated.View>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, justifyContent: 'space-between', paddingHorizontal: 28, paddingVertical: 52 },
  topBand: { alignItems: 'center', paddingBottom: 14, borderBottomWidth: 1 },
  eyebrow: { fontSize: 11, fontWeight: '700', letterSpacing: 1.8 },
  center: { alignItems: 'center', justifyContent: 'center' },
  emblemWrap: { width: 140, height: 140, alignItems: 'center', justifyContent: 'center', marginBottom: 22 },
  halo: { position: 'absolute', width: 96, height: 96, borderRadius: 28, borderWidth: 1.5 },
  badge: {
    width: 92,
    height: 92,
    borderRadius: 26,
    borderWidth: 1.5,
    alignItems: 'center',
    justifyContent: 'center',
    elevation: 6,
    shadowOffset: { width: 0, height: 8 },
    shadowOpacity: 0.16,
    shadowRadius: 16,
  },
  brand: { fontSize: 36, fontWeight: '700', fontFamily: 'serif', letterSpacing: -0.6 },
  tagline: { fontSize: 15, marginTop: 6, textAlign: 'center', lineHeight: 22 },
  footer: { alignItems: 'center', gap: 10 },
  track: { width: 180, height: 5, borderRadius: 999, overflow: 'hidden', borderWidth: 1 },
  fill: { width: 180, height: '100%', borderRadius: 999 },
  status: { fontSize: 13, fontWeight: '500' },
  version: { fontSize: 10, fontWeight: '600', letterSpacing: 1.4, opacity: 0.7 },
});
