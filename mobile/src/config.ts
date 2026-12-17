/** Expo replaces this literal env access at bundle time. No credentials belong here. */
const rawBase = process.env.EXPO_PUBLIC_API_BASE?.trim().replace(/\/+$/, '');
export const apiBase = rawBase ?? '';
export const configurationError = !rawBase
  ? 'Set EXPO_PUBLIC_API_BASE in mobile/.env.local to the existing API address, then restart Expo.'
  : !/^https?:\/\//.test(rawBase)
    ? 'EXPO_PUBLIC_API_BASE must be a complete HTTP or HTTPS API address.'
    : !__DEV__ && !rawBase.startsWith('https://')
      ? 'Release builds require an HTTPS API address.'
      : null;
