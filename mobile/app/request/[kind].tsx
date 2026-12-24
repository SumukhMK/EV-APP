import { leaveRequest, useAndroidBack } from '../../src/navigation/androidBack';
import { useRef, useState } from 'react';
import { Alert, Animated, KeyboardAvoidingView, Platform, ScrollView, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { router, useLocalSearchParams, usePreventRemove } from 'expo-router';
import { RadioButton, TextInput } from 'react-native-paper';
import { Controller, useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { riderRequestSchema, type RiderRequestValues } from '@fleetech/shared/schemas/riderRequest';
import { CATEGORY_LABEL } from '@fleetech/shared/serviceJobLabels';
import { ApiError } from '@fleetech/shared/api/client';
import { failureMessage } from '@fleetech/shared/api/failure';
import { riderWorkspace } from '../../src/api';
import { useRiderWorkspace, riderWorkspaceKey } from '../../src/rider/workspace';
import { Button, CapsLockHint, Failure, Heading, Label, Loading, styles } from '../../src/components/ui';
import { useShakeValidation } from '../../src/components/useShakeValidation';
import { useAppTheme } from '../../src/theme';
import { CurrentLocationButton } from '../../src/location/CurrentLocationButton';
import { requestBlockedReason, requestKind } from '../../src/rider/serviceAvailability';

export default function RequestRoute() {
  useAndroidBack(leaveRequest);
  const { kind } = useLocalSearchParams<{ kind?: string | string[] }>();
  const type = requestKind(kind);
  const workspace = useRiderWorkspace();
  if (!type) return <SafeAreaView style={styles.page}><Heading section="Support" title="Choose a request type" />
    <Label>Open service or roadside assistance from your rental page.</Label><Button onPress={leaveRequest}>Back</Button></SafeAreaView>;
  if (workspace.isPending) return <Loading message="Loading your vehicle…" />;
  if (workspace.error) return <Failure error={workspace.error} retry={() => void workspace.refetch()} />;
  if (!workspace.data) return null;
  const vehicle = workspace.data.rider.currentVehicleId;
  const blocked = requestBlockedReason(workspace.data);
  if (blocked || !vehicle) return <SafeAreaView style={styles.page}><Heading section="Support" title="Request unavailable" />
    <Label>{blocked}</Label><Button onPress={() => void workspace.refetch()}>Refresh status</Button><Button onPress={leaveRequest}>Back</Button></SafeAreaView>;
  return <RequestForm key={type} type={type} vehicle={vehicle} />;
}
function RequestForm({ type, vehicle }: { type: RiderRequestValues['type']; vehicle: string }) {
  const { colors } = useAppTheme();
  const cache = useQueryClient();
  const busy = useRef(false);
  const [canLeave, setCanLeave] = useState(false);
  const [focused, setFocused] = useState<'issue' | 'location' | null>(null);
  const { offsets, shake } = useShakeValidation(['issue', 'location'] as const);
  const form = useForm<RiderRequestValues>({ resolver: zodResolver(riderRequestSchema),
    defaultValues: { type, damage: 'NONE', issue: '', location: '' } });
  const save = useMutation({ mutationFn: riderWorkspace.submitTicket });
  const disablePrevention = usePreventRemove(!canLeave && (form.formState.isDirty || save.isPending), ({ repeat }) => {
    if (busy.current) { Alert.alert('Sending request', 'Please wait while your request is submitted.'); return; }
    Alert.alert('Discard request?', 'Your unsent changes will be lost.', [
      { text: 'Keep editing', style: 'cancel' }, { text: 'Discard', style: 'destructive', onPress: () => { setCanLeave(true); repeat(); } },
    ]);
  });
  const submit = form.handleSubmit(async values => {
    if (busy.current) return;
    busy.current = true;
    try {
      await save.mutateAsync(values);
      form.reset();
      setCanLeave(true);
      disablePrevention();
      await cache.invalidateQueries({ queryKey: riderWorkspaceKey });
      Alert.alert('Request sent', 'Your service ticket was created.', [{ text: 'View tickets', onPress: () => router.replace('/(rider)/service') }], { cancelable: false });
    } catch (cause) {
      if (cause instanceof ApiError && (cause.field === 'issue' || cause.field === 'location')) {
        form.setError(cause.field, { message: cause.message }, { shouldFocus: true });
        shake(cause.field);
      }
      // Reconcile an ambiguous network result without resubmitting the mutation.
      void cache.invalidateQueries({ queryKey: riderWorkspaceKey });
    } finally { busy.current = false; }
  }, errors => {
    const field = errors.issue ? 'issue' : 'location';
    form.setFocus(field); shake(field);
  });
  return <SafeAreaView edges={['top', 'bottom']} style={{ flex: 1, backgroundColor: colors.base.bg }}>
    <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === 'ios' ? 'padding' : 'height'}>
      <ScrollView contentContainerStyle={styles.page} keyboardShouldPersistTaps="handled">
        <Heading section="Support" title={type === 'RSA' ? 'Request roadside assistance' : 'Raise service ticket'} />
        <Label>Assigned vehicle · {vehicle}</Label>
        <Controller control={form.control} name="issue" render={({ field, fieldState }) => <Animated.View style={{ transform: [{ translateX: offsets.issue }] }}>
          <TextInput ref={field.ref} mode="outlined" label="Describe the issue" accessibilityLabel="Describe the issue" multiline maxLength={2000}
            value={field.value} onFocus={() => setFocused('issue')} onBlur={() => { setFocused(null); field.onBlur(); }} onChangeText={field.onChange} error={!!fieldState.error} />
          <CapsLockHint value={field.value} focused={focused === 'issue'} />
          {fieldState.error && <Label accessibilityRole="alert" style={{ color: colors.status.bad.fg }}>{fieldState.error.message}</Label>}
        </Animated.View>} />
        <Label accessibilityRole="header">Visible damage</Label>
        <View>{riderRequestSchema.shape.damage.options.map(damage => <RadioButton.Item key={damage} value={damage} label={CATEGORY_LABEL[damage]}
          status={form.watch('damage') === damage ? 'checked' : 'unchecked'} onPress={() => form.setValue('damage', damage, { shouldDirty: true })} />)}</View>
        <Controller control={form.control} name="location" render={({ field, fieldState }) => <Animated.View style={{ transform: [{ translateX: offsets.location }] }}>
          <TextInput ref={field.ref} mode="outlined" label={type === 'RSA' ? 'Location (required)' : 'Location (optional)'} accessibilityLabel={type === 'RSA' ? 'Location, required for roadside assistance' : 'Location, optional'}
            value={field.value} onFocus={() => setFocused('location')} onBlur={() => { setFocused(null); field.onBlur(); }} onChangeText={field.onChange} maxLength={100} error={!!fieldState.error} />
          <CapsLockHint value={field.value} focused={focused === 'location'} />
          {fieldState.error && <Label accessibilityRole="alert" style={{ color: colors.status.bad.fg }}>{fieldState.error.message}</Label>}
        </Animated.View>} />
        {type === 'RSA' && <Label>Location is required for roadside assistance. Enter an address or landmark, or use your current GPS location.</Label>}
        <CurrentLocationButton getValue={() => form.getValues('location')} onLocate={location => form.setValue('location', location, { shouldDirty: true, shouldValidate: true })} />
        {save.error && <Label accessibilityRole="alert" style={{ color: colors.status.bad.fg }}>{failureMessage(save.error)}</Label>}
        {save.error && !(save.error instanceof ApiError) && <Label>Check your service tickets before trying again; the request may have reached your fleet.</Label>}
        <Button loading={save.isPending} onPress={() => void submit()}>Submit request</Button>
        <Button onPress={leaveRequest}>Cancel</Button>
      </ScrollView>
    </KeyboardAvoidingView>
  </SafeAreaView>;
}
