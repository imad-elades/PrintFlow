import React, { useEffect, useRef } from 'react';
import { Animated, Easing, Image, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Ionicons } from '@expo/vector-icons';
import Svg, { Path, Rect } from 'react-native-svg';
import { useTheme } from '../theme';
import { Badge, Button, P } from '../ui';

const IMAGES = {
  tshirt: require('../../assets/products/tshirt.jpg'),
  hoodie: require('../../assets/products/hoodie.jpg'),
  cap: require('../../assets/products/cap.jpg'),
  polo: require('../../assets/products/polo.jpg'),
  tote: require('../../assets/products/tote.jpg'),
  workwear: require('../../assets/products/workwear.jpg'),
};

const HIGHLIGHTS: { icon: React.ComponentProps<typeof Ionicons>['name']; title: string; desc: string }[] = [
  { icon: 'hardware-chip-outline', title: 'Atelier connecté', desc: 'Suivi temps réel des imprimantes DTF, sécheur et presse.' },
  { icon: 'shield-checkmark-outline', title: 'Qualité contrôlée', desc: 'Validation des visuels et contrôle avant chaque expédition.' },
  { icon: 'card-outline', title: 'Paiements flexibles', desc: 'CMI, YouCan Pay, PayPal, virement ou espèces à la livraison.' },
  { icon: 'finger-print-outline', title: 'Accès sécurisé', desc: 'Connexion Keycloak PKCE et verrouillage biométrique.' },
];

const PROCESS_STEPS = [
  { num: '01', title: 'Choix & visuel', desc: 'Sélectionnez vos textiles et déposez votre logo en quelques touches.' },
  { num: '02', title: 'Devis & validation', desc: 'Tarif clair en MAD, validation du bon à tirer avant lancement.' },
  { num: '03', title: 'Atelier IoT en direct', desc: 'Impression DTF, séchage et pressage suivis par capteurs live.' },
  { num: '04', title: 'Contrôle & livraison', desc: 'Inspection qualité, notifications instantanées et suivi colis.' },
];

const CATALOG_PREVIEW = [
  { key: 'tshirt', title: 'Tee-shirts', sub: 'Coton peigné 180 g/m²' },
  { key: 'hoodie', title: 'Sweats à capuche', sub: 'Molleton 320 g/m²' },
  { key: 'polo', title: 'Polos brodés / DTF', sub: 'Tenues d’équipe' },
  { key: 'cap', title: 'Casquettes', sub: 'Personnalisation face' },
  { key: 'tote', title: 'Tote bags', sub: 'Coton naturel épais' },
  { key: 'workwear', title: 'Workwear', sub: 'Vêtements techniques' },
] as const;

interface HomeScreenProps {
  onLoginPress: () => void;
}

/** Editorial welcome home screen aligned with the PrintFlow web landing theme. */
export default function HomeScreen({ onLoginPress }: HomeScreenProps) {
  const t = useTheme();
  const ins = useSafeAreaInsets();
  const scrollRef = useRef<ScrollView>(null);
  const stepsY = useRef(0);

  const heroFade = useRef(new Animated.Value(0)).current;
  const heroLift = useRef(new Animated.Value(16)).current;

  useEffect(() => {
    Animated.parallel([
      Animated.timing(heroFade, { toValue: 1, duration: 520, easing: Easing.out(Easing.cubic), useNativeDriver: true }),
      Animated.timing(heroLift, { toValue: 0, duration: 540, easing: Easing.out(Easing.cubic), useNativeDriver: true }),
    ]).start();
  }, [heroFade, heroLift]);

  const darkBandBg = t.bg === '#16130f' ? t.surface2 : t.ink;
  const darkBandInk = t.bg === '#16130f' ? t.ink : '#fffdf9';
  const darkBandMuted = t.bg === '#16130f' ? t.text2 : '#c9c0b2';

  return (
    <View style={{ flex: 1, backgroundColor: t.bg }}>
      {/* Top sticky brand bar */}
      <View
        style={[
          styles.topBar,
          {
            paddingTop: ins.top + 10,
            backgroundColor: t.bg,
            borderBottomColor: t.line,
          },
        ]}
      >
        <View style={styles.logoRow}>
          <Svg width={24} height={24} viewBox="0 0 24 24" fill="none">
            <Rect x={4} y={3} width={16} height={7} rx={1.5} stroke={t.accent} strokeWidth={1.8} strokeLinecap="round" strokeLinejoin="round" />
            <Path d="M7 10v4h10v-4" stroke={t.ink} strokeWidth={1.8} strokeLinecap="round" strokeLinejoin="round" />
            <Rect x={7} y={14} width={10} height={7} rx={1} stroke={t.accent} strokeWidth={1.8} strokeLinecap="round" strokeLinejoin="round" />
          </Svg>
          <Text style={[styles.logoText, { color: t.ink }]}>PrintFlow</Text>
        </View>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Se connecter"
          onPress={onLoginPress}
          style={({ pressed }) => [
            styles.navBtn,
            { backgroundColor: t.accent, opacity: pressed ? 0.85 : 1 },
          ]}
        >
          <Text style={[styles.navBtnText, { color: t.accentText }]}>Connexion</Text>
        </Pressable>
      </View>

      <ScrollView
        ref={scrollRef}
        contentContainerStyle={{ paddingBottom: Math.max(32, ins.bottom + 20) }}
        showsVerticalScrollIndicator={false}
      >
        {/* Hero */}
        <Animated.View style={[styles.section, { opacity: heroFade, transform: [{ translateY: heroLift }] }]}>
          <Text style={[styles.eyebrow, { color: t.accent }]}>IMPRESSION TEXTILE À LA DEMANDE</Text>
          <Text accessibilityRole="header" style={[styles.heroTitle, { color: t.ink }]}>
            Votre marque sur chaque textile.{' '}
            <Text style={{ color: t.accent }}>Fabriquée à la commande</Text>, suivie jusqu’à la livraison.
          </Text>
          <P color={t.text2} style={styles.lead}>
            Clients : commandez, validez vos visuels et payez au Maroc. Équipes atelier : pilotez tâches, stocks et jumeau numérique en direct.
          </P>

          <Button label="Accéder à mon espace" onPress={onLoginPress} />
          <Button
            label="Découvrir l’atelier"
            kind="ghost"
            onPress={() => scrollRef.current?.scrollTo({ y: stepsY.current, animated: true })}
          />
          <P small color={t.text2} style={{ marginTop: 10, textAlign: 'center' }}>
            Clients particuliers, entreprises & opérateurs PrintFlow.
          </P>
        </Animated.View>

        {/* Visual Collage matching Web Landing */}
        <View style={[styles.section, { paddingTop: 4 }]}>
          <View style={styles.collage}>
            <View style={[styles.collageMain, { backgroundColor: t.surface2, borderColor: t.line }]}>
              <Image source={IMAGES.tshirt} style={styles.imgFill} resizeMode="cover" />
              <View style={styles.captionPill}>
                <Text style={styles.captionText}>Tee-shirts</Text>
              </View>
            </View>
            <View style={styles.collageCol}>
              <View style={[styles.collageSmall, { backgroundColor: t.surface2, borderColor: t.line }]}>
                <Image source={IMAGES.hoodie} style={styles.imgFill} resizeMode="cover" />
                <View style={styles.captionPill}>
                  <Text style={styles.captionText}>Sweats</Text>
                </View>
              </View>
              <View style={[styles.collageSmall, { backgroundColor: t.surface2, borderColor: t.line }]}>
                <Image source={IMAGES.cap} style={styles.imgFill} resizeMode="cover" />
                <View style={styles.captionPill}>
                  <Text style={styles.captionText}>Casquettes</Text>
                </View>
              </View>
            </View>
          </View>
        </View>

        {/* Trust Grid */}
        <View style={styles.section}>
          <View style={styles.trustGrid}>
            {HIGHLIGHTS.map((h) => (
              <View key={h.title} style={[styles.trustCard, { backgroundColor: t.surface, borderColor: t.line }]}>
                <View style={[styles.iconCircle, { backgroundColor: t.surface2 }]}>
                  <Ionicons name={h.icon} size={20} color={t.accent} />
                </View>
                <Text style={[styles.cardTitle, { color: t.ink }]}>{h.title}</Text>
                <Text style={[styles.cardDesc, { color: t.text2 }]}>{h.desc}</Text>
              </View>
            ))}
          </View>
        </View>

        {/* Process Steps */}
        <View
          onLayout={(e) => { stepsY.current = e.nativeEvent.layout.y - 12; }}
          style={[styles.altSection, { backgroundColor: t.surface, borderColor: t.line }]}
        >
          <View style={styles.rowBetween}>
            <Text style={[styles.sectionTitle, { color: t.ink }]}>Comment ça fonctionne</Text>
            <Badge label="4 étapes" tone="accent" />
          </View>
          <P small color={t.text2} style={{ marginBottom: 14 }}>
            De la création de commande jusqu’au suivi de fabrication dans l’atelier.
          </P>
          {PROCESS_STEPS.map((st) => (
            <View key={st.num} style={[styles.stepCard, { backgroundColor: t.bg, borderColor: t.line }]}>
              <Text style={[styles.stepNum, { color: t.accent }]}>{st.num}</Text>
              <View style={{ flex: 1 }}>
                <Text style={[styles.cardTitle, { color: t.ink }]}>{st.title}</Text>
                <Text style={[styles.cardDesc, { color: t.text2 }]}>{st.desc}</Text>
              </View>
            </View>
          ))}
        </View>

        {/* Catalog Horizontal Strip */}
        <View style={styles.section}>
          <Text style={[styles.sectionTitle, { color: t.ink, marginBottom: 4 }]}>Supports disponibles</Text>
          <P small color={t.text2} style={{ marginBottom: 12 }}>
            Catalogue prêt pour l’impression DTF, le séchage tunnel et la presse à chaud.
          </P>
          <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: 12, paddingRight: 8 }}>
            {CATALOG_PREVIEW.map((item) => (
              <Pressable
                key={item.key}
                accessibilityRole="button"
                onPress={onLoginPress}
                style={({ pressed }) => [
                  styles.prodCard,
                  { backgroundColor: t.surface, borderColor: t.line, opacity: pressed ? 0.9 : 1 },
                ]}
              >
                <Image source={IMAGES[item.key]} style={styles.prodImg} resizeMode="cover" />
                <View style={{ padding: 12 }}>
                  <Text style={[styles.cardTitle, { color: t.ink }]}>{item.title}</Text>
                  <Text style={[styles.cardDesc, { color: t.text2 }]}>{item.sub}</Text>
                </View>
              </Pressable>
            ))}
          </ScrollView>
        </View>

        {/* Dark CTA Band */}
        <View style={styles.section}>
          <View style={[styles.band, { backgroundColor: darkBandBg }]}>
            <Text style={[styles.bandTitle, { color: darkBandInk }]}>Prêt à lancer votre série ?</Text>
            <Text style={{ color: darkBandMuted, fontSize: 14, lineHeight: 20, marginBottom: 16 }}>
              Connectez-vous via Keycloak pour commander en boutique ou accéder aux postes atelier et au jumeau live.
            </Text>
            <Pressable
              accessibilityRole="button"
              onPress={onLoginPress}
              style={({ pressed }) => [
                styles.bandBtn,
                { backgroundColor: t.accent, opacity: pressed ? 0.88 : 1 },
              ]}
            >
              <Text style={{ color: t.accentText, fontWeight: '700', fontSize: 15 }}>Se connecter à PrintFlow</Text>
            </Pressable>
          </View>
        </View>
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  topBar: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: 18,
    paddingBottom: 12,
    borderBottomWidth: 1,
  },
  logoRow: { flexDirection: 'row', alignItems: 'center', gap: 9 },
  logoText: { fontSize: 19, fontWeight: '700', letterSpacing: -0.3 },
  navBtn: { borderRadius: 999, paddingHorizontal: 16, paddingVertical: 8 },
  navBtnText: { fontSize: 13, fontWeight: '700' },
  section: { paddingHorizontal: 18, paddingVertical: 18 },
  altSection: { paddingHorizontal: 18, paddingVertical: 22, borderTopWidth: 1, borderBottomWidth: 1 },
  eyebrow: { fontSize: 11, fontWeight: '700', letterSpacing: 1.4, marginBottom: 10 },
  heroTitle: { fontSize: 33, lineHeight: 38, fontWeight: '700', fontFamily: 'serif', letterSpacing: -0.5 },
  lead: { marginTop: 12, marginBottom: 16 },
  collage: { flexDirection: 'row', gap: 10, height: 220 },
  collageMain: { flex: 1.1, borderRadius: 16, overflow: 'hidden', borderWidth: 1 },
  collageCol: { flex: 0.9, gap: 10 },
  collageSmall: { flex: 1, borderRadius: 16, overflow: 'hidden', borderWidth: 1 },
  imgFill: { width: '100%', height: '100%' },
  captionPill: { position: 'absolute', left: 8, bottom: 8, backgroundColor: '#1f1b16cc', paddingHorizontal: 10, paddingVertical: 3, borderRadius: 999 },
  captionText: { color: '#fff', fontSize: 11, fontWeight: '600' },
  trustGrid: { flexDirection: 'row', flexWrap: 'wrap', gap: 10 },
  trustCard: { flexBasis: '48%', flexGrow: 1, borderRadius: 16, borderWidth: 1, padding: 14 },
  iconCircle: { width: 36, height: 36, borderRadius: 18, alignItems: 'center', justifyContent: 'center', marginBottom: 8 },
  cardTitle: { fontSize: 14, fontWeight: '700', marginBottom: 3 },
  cardDesc: { fontSize: 12, lineHeight: 17 },
  rowBetween: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginBottom: 4 },
  sectionTitle: { fontSize: 23, fontWeight: '700', fontFamily: 'serif', letterSpacing: -0.3 },
  stepCard: { flexDirection: 'row', gap: 12, alignItems: 'flex-start', borderRadius: 14, borderWidth: 1, padding: 14, marginBottom: 10 },
  stepNum: { fontSize: 13, fontWeight: '700', letterSpacing: 1, marginTop: 2 },
  prodCard: { width: 158, borderRadius: 16, borderWidth: 1, overflow: 'hidden' },
  prodImg: { width: '100%', height: 112 },
  band: { borderRadius: 22, padding: 22 },
  bandTitle: { fontSize: 24, fontWeight: '700', fontFamily: 'serif', marginBottom: 6 },
  bandBtn: { borderRadius: 999, paddingVertical: 13, paddingHorizontal: 20, alignItems: 'center' },
});
