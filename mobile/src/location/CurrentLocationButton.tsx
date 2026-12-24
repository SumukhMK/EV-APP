import { useEffect, useRef, useState } from 'react';
import { Linking } from 'react-native';
import * as Location from 'expo-location';
import { Button, Label } from '../components/ui';
import { tokens } from '../api';
import { useAppTheme } from '../theme';
import { canApplyLocation, currentLocation, LocationFailure } from './locationRequest';

export function CurrentLocationButton({ getValue, onLocate }: { getValue(): string; onLocate(value: string): void }) {
  const { colors } = useAppTheme();
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [failure, setFailure] = useState<LocationFailure | null>(null);
  const mounted = useRef(true);
  const pending = useRef(false);
  useEffect(() => { mounted.current = true; return () => { mounted.current = false; }; }, []);
  async function locate() {
    if (pending.current) return;
    pending.current = true; setBusy(true); setFailure(null); setMessage(null);
    const start = { session: tokens.currentSessionVersion(), text: getValue() };
    try {
      const point = await currentLocation({
        requestPermission: async () => {
          const permission = await Location.getForegroundPermissionsAsync();
          return permission.granted || !permission.canAskAgain ? permission : Location.requestForegroundPermissionsAsync();
        },
        reverseGeocode: Location.reverseGeocodeAsync,
        servicesEnabled: Location.hasServicesEnabledAsync,
        position: async () => (await Location.getCurrentPositionAsync({ accuracy: Location.Accuracy.High })).coords,
      });
      if (!mounted.current || start.session !== tokens.currentSessionVersion()) return;
      if (!canApplyLocation(start, { session: tokens.currentSessionVersion(), text: getValue(), mounted: mounted.current })) {
        setMessage('You edited the location while GPS was loading. Your text has been kept.'); return;
      }
      onLocate(point.text);
      setMessage(point.accuracy === null ? 'Current address added. You can edit them or add a landmark.'
        : `Current address added. Phone-reported accuracy: about ${point.accuracy} m. Check the location before sending.`);
    } catch (cause) {
      if (mounted.current && start.session === tokens.currentSessionVersion()) setFailure(cause instanceof LocationFailure ? cause
        : new LocationFailure('UNAVAILABLE', 'Could not access your location. Enter it manually or check app permissions.', cause));
    } finally { pending.current = false; if (mounted.current) setBusy(false); }
  }
  return <>
    <Button loading={busy} onPress={() => void locate()} accessibilityLabel="Use current GPS location">Use current location</Button>
    {busy && <Label accessibilityRole="progressbar">Getting your current GPS location…</Label>}
    {message && <Label accessibilityLiveRegion="polite">{message}</Label>}
    {failure && <Label accessibilityRole="alert" style={{ color: colors.status.bad.fg }}>{failure.message}</Label>}
    {failure?.code === 'BLOCKED' && <Button onPress={() => { void Linking.openSettings().catch(() => {
      if (mounted.current) setFailure(new LocationFailure('BLOCKED', 'Open your phone settings and allow location for this app, or enter the location manually.'));
    }); }}>Open app settings</Button>}
  </>;
}
