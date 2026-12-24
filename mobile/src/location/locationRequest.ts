import type { LocationGeocodedAddress } from 'expo-location';

type Address = Partial<LocationGeocodedAddress>;

function addressText(address: Address) {
  const street = [address.streetNumber, address.street].filter(Boolean).join(' ');
  const parts = [street || address.name, address.district, address.city, address.region, address.postalCode];
  const formatted = address.formattedAddress?.trim() || [...new Set(parts.filter(Boolean))].join(', ');
  const text = formatted.replace(/\s+/g, ' ').trim();
  if (/^[+-]?[\d.]+,\s*[+-]?[\d.]+$/.test(text)) return '';
  if (text.length <= 100) return text;
  const short = text.slice(0, 100);
  const boundary = Math.max(short.lastIndexOf(','), short.lastIndexOf(' '));
  return short.slice(0, boundary > 0 ? boundary : 100).replace(/[, ]+$/, '');
}

export interface LocationPort {
  requestPermission(): Promise<{ granted: boolean; canAskAgain: boolean }>;
  reverseGeocode(point: { latitude: number; longitude: number }): Promise<Address[]>;
  servicesEnabled(): Promise<boolean>;
  position(): Promise<{ latitude: number; longitude: number; accuracy: number | null }>;
}
export class LocationFailure extends Error {
  readonly code: 'DENIED' | 'BLOCKED' | 'SERVICES_OFF' | 'UNAVAILABLE' | 'TIMEOUT';
  constructor(code: LocationFailure['code'], message: string, cause?: unknown) {
    super(message, { cause }); this.name = 'LocationFailure'; this.code = code;
  }
}

/** One fresh foreground fix, requested by the rider; no cached or background tracking. */
export async function currentLocation(port: LocationPort, timeoutMs = 30_000) {
  const permission = await port.requestPermission();
  if (!permission.granted) throw new LocationFailure(permission.canAskAgain ? 'DENIED' : 'BLOCKED',
    'Location permission was not granted. Enter your location manually or allow access in app settings.');
  if (!await port.servicesEnabled()) throw new LocationFailure('SERVICES_OFF', 'Location services are off. Turn them on, or enter your location manually.');
  let timer: ReturnType<typeof setTimeout> | undefined;
  try {
    const timeout = new Promise<never>((_, reject) => {
      timer = setTimeout(() => reject(new LocationFailure('TIMEOUT',
        'Location lookup timed out. Enter an address or landmark, or try again.')), timeoutMs);
    });
    const point = await Promise.race([port.position(), timeout]);
    if (!Number.isFinite(point.latitude) || !Number.isFinite(point.longitude) || Math.abs(point.latitude) > 90 || Math.abs(point.longitude) > 180) {
      throw new LocationFailure('UNAVAILABLE', 'The phone returned an invalid location. Enter your location manually.');
    }
    const { latitude, longitude } = point;
    const matches = await Promise.race([port.reverseGeocode({ latitude, longitude }), timeout]);
    const text = matches.map(addressText).find(Boolean);
    if (!text) throw new LocationFailure('UNAVAILABLE', 'No address found. Enter a nearby landmark or address manually.');
    return { text,
      accuracy: point.accuracy !== null && Number.isFinite(point.accuracy) && point.accuracy >= 0 ? Math.ceil(point.accuracy) : null };
  } catch (cause) {
    if (cause instanceof LocationFailure) throw cause;
    throw new LocationFailure('UNAVAILABLE', 'Your current location is unavailable. Check GPS access, or enter your location manually.', cause);
  } finally { if (timer !== undefined) clearTimeout(timer); }
}

export function canApplyLocation(start: { session: number; text: string }, current: { session: number; text: string; mounted: boolean }) {
  return current.mounted && start.session === current.session && start.text === current.text;
}
