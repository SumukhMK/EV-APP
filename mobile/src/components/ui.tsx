import type { ComponentProps, PropsWithChildren } from 'react';
import { ActivityIndicator, StyleSheet, Text, View, type TextProps, type ViewStyle } from 'react-native';
import { Button as PaperButton, Portal, Snackbar } from 'react-native-paper';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { radius } from '@fleetech/shared/design/tokens';
import { spacing as s, typeSize, touchTarget } from '@fleetech/shared/design/metrics';
import { VEHICLE_STATE_LABEL, VEHICLE_STATE_TONE } from '@fleetech/shared/labels';
import type { VehicleState } from '@fleetech/shared/types';
import { failureMessage } from '@fleetech/shared/api/failure';
import { useAppTheme } from '../theme';
import { CAPS_LOCK_HINT, capsLockLikely } from './capsLock';

/** One outline for native actions, including custom action rows and icon controls. */
export function useButtonOutline(destructive = false) {
  const { colors } = useAppTheme();
  return { borderWidth: 1, borderRadius: radius.md, borderColor: destructive ? colors.status.bad.fg : colors.neutral[600] };
}

/** All mobile buttons use the same unfilled outline and accessible touch target. */
export function Button({ destructive = false, loading = false, ...props }: Omit<ComponentProps<typeof PaperButton>, 'mode' | 'buttonColor'> & { destructive?: boolean }) {
  const outline = useButtonOutline(destructive);
  const { colors } = useAppTheme();
  const textColor = destructive ? colors.status.bad.fg : props.textColor ?? colors.base.accent;
  // Paper's animated spinner uses StyleSheet.absoluteFillObject, removed in RN 0.88.
  // Render one native indicator in the icon slot for every mobile loading action.
  return <PaperButton {...props} loading={false} icon={loading ? () => <ActivityIndicator size="small" color={textColor} /> : props.icon}
    accessibilityState={{ ...props.accessibilityState, busy: loading }} textColor={textColor} mode="outlined" style={[props.style, outline]}
    contentStyle={[{ minHeight: touchTarget }, props.contentStyle]} />;
}

export function Label({ style, ...props }: TextProps) {
  const { colors } = useAppTheme();
  const size = StyleSheet.flatten(style)?.fontSize ?? typeSize.body;
  return <Text {...props} style={[styles.text, { color: colors.base.text, lineHeight: size * 1.55 }, style]} />;
}

/** Floating feedback uses the same tokens and placement throughout the mobile app. */
export function FloatingNotification({ message, onDismiss }: { message: string; onDismiss(): void }) {
  const { colors } = useAppTheme();
  const insets = useSafeAreaInsets();
  return <Portal><Snackbar visible onDismiss={onDismiss} duration={6000}
    wrapperStyle={{ bottom: insets.bottom + s.lg, paddingHorizontal: s.sm }}
    style={{ backgroundColor: colors.base.inverseSurface, borderRadius: radius.md }}
    action={{ label: 'Dismiss', textColor: colors.base.inverseText, onPress: onDismiss }}>
    <Label accessibilityRole="alert" accessibilityLiveRegion="polite" style={{ color: colors.base.inverseText }}>{message}</Label>
  </Snackbar></Portal>;
}
export function Panel({ children, style }: PropsWithChildren<{ style?: ViewStyle }>) {
  const { colors } = useAppTheme();
  return <View style={[styles.panel, { backgroundColor: colors.base.surface, borderColor: colors.base.divider }, style]}>{children}</View>;
}
export function Heading({ section, title }: { section: string; title: string }) {
  const { colors } = useAppTheme();
  return <View style={styles.heading}>
    <Label style={{ fontSize: typeSize.overline, letterSpacing: 1.4, color: colors.neutral[500] }}>{section.toUpperCase()}</Label>
    <Label accessibilityRole="header" style={{ fontSize: typeSize.heading }}>{title}</Label>
  </View>;
}
export function StateBadge({ state }: { state: VehicleState }) {
  const { colors } = useAppTheme();
  const tone = colors.status[VEHICLE_STATE_TONE[state]];
  return <Label style={{ alignSelf: 'flex-start', color: tone.fg, backgroundColor: tone.bg, borderRadius: radius.sm,
    paddingVertical: s.xs, paddingHorizontal: s.sm, fontSize: typeSize.caption }}>{VEHICLE_STATE_LABEL[state]}</Label>;
}
export function Loading({ message = 'Loading…' }: { message?: string }) {
  const { colors } = useAppTheme();
  return <View accessibilityRole="progressbar" accessibilityLabel={message} style={styles.notice}>
    <ActivityIndicator color={colors.base.accent} /><Label>{message}</Label>
  </View>;
}
export function Failure({ error, retry }: { error: unknown; retry: () => void }) {
  const { colors } = useAppTheme();
  return <Panel><Label accessibilityRole="alert" style={{ color: colors.status.bad.fg }}>{failureMessage(error)}</Label>
    <Button onPress={retry}>Try again</Button></Panel>;
}
/** Shown under a focused field whose text looks typed with Caps Lock on. */
export function CapsLockHint({ value, focused }: { value: string; focused: boolean }) {
  const { colors } = useAppTheme();
  if (!focused || !capsLockLikely(value)) return null;
  return <Label accessibilityLiveRegion="polite" style={{ fontSize: typeSize.caption, color: colors.status.warn.fg }}>{CAPS_LOCK_HINT}</Label>;
}
export const styles = StyleSheet.create({
  text: { fontFamily: 'Inter', fontSize: typeSize.body, lineHeight: typeSize.body * 1.55 },
  page: { padding: s.lg, gap: s.lg, paddingBottom: s.xxl },
  panel: { padding: s.lg, borderWidth: 1, borderRadius: radius.md, gap: s.md },
  heading: { gap: s.xs, marginBottom: s.xs },
  row: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: s.sm },
  notice: { padding: s.xxl, gap: s.lg, alignItems: 'center' },
  muted: { fontSize: typeSize.caption },
});
