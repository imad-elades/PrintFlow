import React from 'react';
import { ActivityIndicator, Pressable, RefreshControl, ScrollView, StyleSheet, Text, TextInput, View, ViewStyle, TextInputProps } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useTheme } from './theme';

export function Screen({ children, onRefresh, refreshing, scroll = true, pad = true }: { children: React.ReactNode; onRefresh?: () => void; refreshing?: boolean; scroll?: boolean; pad?: boolean }) {
  const t = useTheme(); const ins = useSafeAreaInsets();
  const style = { flex: 1, backgroundColor: t.bg } as ViewStyle;
  if (!scroll) return <View style={[style, { paddingTop: ins.top }]}>{children}</View>;
  return <ScrollView style={style} contentContainerStyle={{ padding: pad ? 16 : 0, paddingTop: (pad ? 16 : 0) + ins.top, paddingBottom: 32 }} keyboardShouldPersistTaps="handled"
    refreshControl={onRefresh ? <RefreshControl refreshing={!!refreshing} onRefresh={onRefresh} tintColor={t.accent} /> : undefined}>{children}</ScrollView>;
}
export const H1 = ({ children }: { children: React.ReactNode }) => { const t = useTheme(); return <Text accessibilityRole="header" style={{ fontSize: 28, fontWeight: '700', color: t.ink, marginBottom: 4, fontFamily: 'serif' }}>{children}</Text>; };
export const Sub = ({ children }: { children: React.ReactNode }) => { const t = useTheme(); return <Text style={{ color: t.text2, fontSize: 14, marginBottom: 14, lineHeight: 20 }}>{children}</Text>; };
export const P = ({ children, bold, small, color, style }: { children: React.ReactNode; bold?: boolean; small?: boolean; color?: string; style?: any }) => { const t = useTheme(); return <Text style={[{ color: color ?? t.ink, fontSize: small ? 13 : 15, fontWeight: bold ? '600' : '400', lineHeight: small ? 18 : 21 }, style]}>{children}</Text>; };
export function Card({ children, onPress, style }: { children: React.ReactNode; onPress?: () => void; style?: ViewStyle }) {
  const t = useTheme(); const s = { backgroundColor: t.surface, borderColor: t.line, borderWidth: 1, borderRadius: 16, padding: 14, marginBottom: 12 } as ViewStyle;
  return onPress ? <Pressable accessibilityRole="button" onPress={onPress} style={({ pressed }) => [s, style, pressed && { opacity: 0.85 }]}>{children}</Pressable> : <View style={[s, style]}>{children}</View>;
}
export function Button({ label, onPress, kind = 'primary', disabled, busy }: { label: string; onPress: () => void; kind?: 'primary' | 'ghost' | 'danger'; disabled?: boolean; busy?: boolean }) {
  const t = useTheme(); const bg = kind === 'primary' ? t.accent : kind === 'danger' ? t.bad : 'transparent'; const fg = kind === 'ghost' ? t.ink : kind === 'primary' ? t.accentText : '#fff';
  return <Pressable accessibilityRole="button" accessibilityLabel={label} disabled={disabled || busy} onPress={onPress}
    style={({ pressed }) => ({ backgroundColor: bg, borderColor: kind === 'ghost' ? t.line : bg, borderWidth: 1, borderRadius: 999, paddingVertical: 13, paddingHorizontal: 20, alignItems: 'center', opacity: disabled ? 0.45 : pressed ? 0.85 : 1, marginTop: 8 })}>
    {busy ? <ActivityIndicator color={fg} /> : <Text style={{ color: fg, fontWeight: '600', fontSize: 15 }}>{label}</Text>}</Pressable>;
}
export function Field(props: TextInputProps & { label: string }) {
  const t = useTheme(); const { label, ...rest } = props;
  return <View style={{ marginBottom: 12 }}><Text style={{ color: t.text2, fontSize: 12, fontWeight: '600', marginBottom: 5 }}>{label}</Text>
    <TextInput placeholderTextColor={t.text2} accessibilityLabel={label} {...rest} style={[{ backgroundColor: t.surface, color: t.ink, borderColor: t.line, borderWidth: 1, borderRadius: 12, paddingHorizontal: 13, paddingVertical: 11, fontSize: 15 }, rest.style]} /></View>;
}
export function Badge({ label, tone = 'neutral' }: { label: string; tone?: 'neutral' | 'ok' | 'warn' | 'bad' | 'accent' }) {
  const t = useTheme(); const c = tone === 'ok' ? t.ok : tone === 'warn' ? t.warn : tone === 'bad' ? t.bad : tone === 'accent' ? t.accent : t.text2;
  return <View style={{ alignSelf: 'flex-start', borderColor: c, borderWidth: 1, borderRadius: 999, paddingHorizontal: 9, paddingVertical: 2 }}><Text style={{ color: c, fontSize: 11, fontWeight: '700' }}>{label}</Text></View>;
}
export function ErrorBox({ text }: { text?: string }) { const t = useTheme(); return text ? <View accessibilityRole="alert" style={{ backgroundColor: t.bad + '18', borderColor: t.bad, borderWidth: 1, borderRadius: 12, padding: 12, marginBottom: 12 }}><Text style={{ color: t.bad, fontSize: 14 }}>{text}</Text></View> : null; }
export function Empty({ text }: { text: string }) { const t = useTheme(); return <View style={{ padding: 28, alignItems: 'center' }}><Text style={{ color: t.text2, textAlign: 'center' }}>{text}</Text></View>; }
export function Loading() { const t = useTheme(); return <View style={{ padding: 40 }}><ActivityIndicator color={t.accent} /></View>; }
export function Kpi({ label, value, tone }: { label: string; value: string | number; tone?: 'ok' | 'warn' | 'bad' }) {
  const t = useTheme(); const c = tone === 'bad' ? t.bad : tone === 'warn' ? t.warn : tone === 'ok' ? t.ok : t.ink;
  return <View style={{ flexBasis: '47%', flexGrow: 1, backgroundColor: t.surface, borderColor: t.line, borderWidth: 1, borderRadius: 16, padding: 14 }}>
    <Text style={{ color: c, fontSize: 26, fontWeight: '700' }}>{value}</Text><Text style={{ color: t.text2, fontSize: 12, marginTop: 2 }}>{label}</Text></View>;
}
export const Grid = ({ children }: { children: React.ReactNode }) => <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 10, marginBottom: 14 }}>{children}</View>;
export function Segmented<T extends string>({ items, value, onChange }: { items: { key: T; label: string }[]; value: T; onChange: (k: T) => void }) {
  const t = useTheme();
  return <View style={{ flexDirection: 'row', backgroundColor: t.surface2, borderRadius: 999, padding: 3, marginBottom: 14 }}>{items.map(i => <Pressable key={i.key} accessibilityRole="tab" accessibilityState={{ selected: value === i.key }} onPress={() => onChange(i.key)}
    style={{ flex: 1, paddingVertical: 8, borderRadius: 999, alignItems: 'center', backgroundColor: value === i.key ? t.surface : 'transparent' }}><Text style={{ color: value === i.key ? t.ink : t.text2, fontWeight: '600', fontSize: 13 }}>{i.label}</Text></Pressable>)}</View>;
}
export function Bars({ data, max }: { data: { label: string; value: number }[]; max?: number }) {
  const t = useTheme(); const m = max ?? Math.max(1, ...data.map(d => d.value));
  return <View>{data.map(d => <View key={d.label} style={{ marginBottom: 8 }}><View style={{ flexDirection: 'row', justifyContent: 'space-between' }}><Text style={{ color: t.text2, fontSize: 12 }}>{d.label}</Text><Text style={{ color: t.ink, fontSize: 12, fontWeight: '600' }}>{d.value}</Text></View>
    <View style={{ height: 8, backgroundColor: t.surface2, borderRadius: 4, marginTop: 3 }}><View style={{ height: 8, width: `${Math.min(100, (d.value / m) * 100)}%`, backgroundColor: t.accent, borderRadius: 4 }} /></View></View>)}</View>;
}
export function Timeline({ steps, labels, index }: { steps: readonly string[]; labels: Record<string, string>; index: number }) {
  const t = useTheme();
  return <View style={{ marginTop: 10 }}><View style={{ flexDirection: 'row', alignItems: 'center' }}>{steps.map((s, i) => <React.Fragment key={s}>
    <View accessibilityLabel={labels[s]} style={{ width: 14, height: 14, borderRadius: 7, backgroundColor: i <= index ? t.accent : t.surface2, borderColor: i <= index ? t.accent : t.line, borderWidth: 1 }} />
    {i < steps.length - 1 && <View style={{ flex: 1, height: 3, backgroundColor: i < index ? t.accent : t.surface2 }} />}</React.Fragment>)}</View>
    <Text style={{ color: t.ink, fontSize: 13, fontWeight: '600', marginTop: 6 }}>{labels[steps[Math.max(0, index)]]}</Text></View>;
}
export const s = StyleSheet.create({ row: { flexDirection: 'row', alignItems: 'center', gap: 8 }, between: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' } });
