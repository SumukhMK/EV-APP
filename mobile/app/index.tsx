import { useRef, useState } from 'react';
import { Animated, KeyboardAvoidingView, Platform, ScrollView, View } from 'react-native';
import { Redirect } from 'expo-router';
import { TextInput } from 'react-native-paper';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Controller, useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { loginSchema, type LoginValues } from '@fleetech/shared/schemas/login';
import { ApiError } from '@fleetech/shared/api/client';
import { failureMessage } from '@fleetech/shared/api/failure';
import { spacing as s, typeSize, touchTarget } from '@fleetech/shared/design/metrics';
import { useSession } from '../src/session/SessionProvider';
import { useAppTheme } from '../src/theme';
import { Button, CapsLockHint, Heading, Label, Loading, Panel, styles } from '../src/components/ui';
import { configurationError } from '../src/config';
import { useShakeValidation } from '../src/components/useShakeValidation';

export default function Login() {
  const session = useSession();
  const { colors, mode, toggle } = useAppTheme();
  const [error, setError] = useState<string | null>(null);
  const [revealPassword, setRevealPassword] = useState(false);
  const [focused, setFocused] = useState<keyof LoginValues | null>(null);
  const { offsets, shake } = useShakeValidation(['email', 'password'] as const);
  const submitting = useRef(false);
  const { control, handleSubmit, setFocus, setError: setFieldError, formState: { isSubmitting } } = useForm<LoginValues>({
    resolver: zodResolver(loginSchema), defaultValues: { email: '', password: '' },
  });
  const onSubmit = handleSubmit(submit, errors => {
    const field = errors.email ? 'email' : 'password';
    setFocus(field);
    shake(field);
  });
  if (session.restoring) return <Loading message="Restoring your session…" />;
  if (session.user) return <Redirect href="/(rider)" />;
  async function submit(values: LoginValues) {
    if (submitting.current) return;
    submitting.current = true;
    setError(null);
    try {
      await session.signIn(values.email, values.password);
    } catch (cause) {
      if (cause instanceof ApiError && (cause.field === 'email' || cause.field === 'password')) {
        setFieldError(cause.field, { message: cause.message }, { shouldFocus: true });
      } else setError(failureMessage(cause));
    } finally { submitting.current = false; }
  }
  return <SafeAreaView style={{ flex: 1, backgroundColor: colors.base.bg }}>
    <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === 'ios' ? 'padding' : 'height'}>
      <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={{ flexGrow: 1, justifyContent: 'center', padding: s.lg }}>
        <View style={{ width: '100%', maxWidth: 392, alignSelf: 'center', gap: s.xl }}>
          <View><Label style={{ fontSize: typeSize.overline, letterSpacing: 1.6, color: colors.neutral[500] }}>E-CONNECTS</Label>
            <Label accessibilityRole="header" style={{ fontSize: typeSize.heading }}>FleeTech <Label style={{ color: colors.base.accent, fontSize: typeSize.heading }}>OS</Label></Label>
            <Label style={{ color: colors.neutral[400], fontSize: typeSize.small }}>Your rental · Rider</Label></View>
          <Panel>
            <Heading section="Your workspace" title="Sign in" />
            {configurationError ? <Label accessibilityRole="alert">{configurationError}</Label> : <>
              {(error || session.error) && <Label accessibilityRole="alert" style={{ color: colors.status.bad.fg }}>{error || session.error}</Label>}
              {!error && !session.error && session.notice && <Label accessibilityRole="alert">{session.notice}</Label>}
              <Controller control={control} name="email" render={({ field, fieldState }) => <Animated.View style={{ transform: [{ translateX: offsets.email }] }}>
                <TextInput ref={field.ref} mode="outlined" label="Email" value={field.value}
                  onChangeText={field.onChange} onFocus={() => setFocused('email')} onBlur={() => { setFocused(null); field.onBlur(); }} keyboardType="email-address" autoCapitalize="none" autoCorrect={false}
                  autoComplete="email" textContentType="username" returnKeyType="next" onSubmitEditing={() => setFocus('password')}
                  error={!!fieldState.error} accessibilityLabel="Email" />
                <CapsLockHint value={field.value} focused={focused === 'email'} />
                {fieldState.error && <Label accessibilityRole="alert" style={{ color: colors.status.bad.fg }}>{fieldState.error.message}</Label>}
              </Animated.View>} />
              <Controller control={control} name="password" render={({ field, fieldState }) => <Animated.View style={{ transform: [{ translateX: offsets.password }] }}>
                <TextInput ref={field.ref} mode="outlined" label="Password" value={field.value}
                  onChangeText={field.onChange} onFocus={() => setFocused('password')} onBlur={() => { setFocused(null); field.onBlur(); }} secureTextEntry={!revealPassword} autoCapitalize="none" autoCorrect={false}
                  autoComplete="current-password" textContentType="password" returnKeyType="go" onSubmitEditing={() => void onSubmit()}
                  right={<TextInput.Icon icon={revealPassword ? 'eye-off-outline' : 'eye-outline'}
                    accessibilityLabel={revealPassword ? 'Hide password' : 'Show password'}
                    accessibilityRole="button" accessibilityState={{ selected: revealPassword }}
                    onPress={() => setRevealPassword((value) => !value)} />}
                  error={!!fieldState.error} accessibilityLabel="Password" />
                <CapsLockHint value={field.value} focused={focused === 'password'} />
                {fieldState.error && <Label accessibilityRole="alert" style={{ color: colors.status.bad.fg }}>{fieldState.error.message}</Label>}
              </Animated.View>} />
              <Button contentStyle={{ minHeight: touchTarget }} loading={isSubmitting} onPress={() => void onSubmit()} accessibilityLabel="Sign in to your rider account">Sign in</Button>
              <Label style={{ color: colors.neutral[500], fontSize: typeSize.caption }}>Use the rider login provided by your fleet.</Label>
              {session.error && <View style={styles.row}><Button onPress={() => void session.restore()}>Retry session</Button>
                <Button onPress={() => void session.signOut()}>Clear saved login</Button></View>}
            </>}
          </Panel>
          <Button icon={mode === 'dark' ? 'white-balance-sunny' : 'moon-waning-crescent'} onPress={toggle}>
            {mode === 'dark' ? 'Switch to Saffron Day' : 'Switch to Nocturne Night'}
          </Button>
        </View>
      </ScrollView>
    </KeyboardAvoidingView>
  </SafeAreaView>;
}
