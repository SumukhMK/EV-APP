import './nativeRuntime';
import * as SecureStore from 'expo-secure-store';
import { createApiClient } from '@fleetech/shared/api/client';
import { createAuthApi } from '@fleetech/shared/api/auth';
import { createVehiclesApi } from '@fleetech/shared/api/vehicles';
import { createDashboardApi } from '@fleetech/shared/api/dashboard';
import { createRiderWorkspaceApi } from '@fleetech/shared/api/riderWorkspace';
import { apiBase } from './config';
import { createTokenStore } from './session/tokenStore';
import { createAwayTracker } from './session/awayLimit';

const key = 'fleetech.session';
const lastSeenKey = 'fleetech.session.lastSeen';
const options: SecureStore.SecureStoreOptions = { keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY };
export const tokens = createTokenStore({
  read: () => SecureStore.getItemAsync(key, options),
  write: value => SecureStore.setItemAsync(key, value, options),
  remove: () => SecureStore.deleteItemAsync(key, options),
});
export const away = createAwayTracker({
  read: () => SecureStore.getItemAsync(lastSeenKey, options),
  write: value => SecureStore.setItemAsync(lastSeenKey, value, options),
  remove: () => SecureStore.deleteItemAsync(lastSeenKey, options),
});
export const client = createApiClient({ baseUrl: apiBase, tokens });
export const auth = createAuthApi(client, tokens);
export const vehicles = createVehiclesApi(client);
export const dashboard = createDashboardApi(client);
export const riderWorkspace = createRiderWorkspaceApi(client);
