import { ApiError } from '../lib/api/client';
import type { DemoUser } from './sessionContext';

export const DEMO_MOBILITY = { id: 'demo-g1', name: 'G1 Mobility Rentals' };

export const DEMO_ACCOUNTS: DemoUser[] = [
  { name: 'Meenakshi Iyer', roleKey: 'FLEET_ADMIN', email: 'meenakshi@g1mobility.in' },
  { name: 'Priya Menon', roleKey: 'SUPER_ADMIN', email: 'priya@g1mobility.in' },
  { name: 'Abhinandan', roleKey: 'SERVICE_MANAGER', email: 'abhinandan@g1mobility.in' },
  { name: 'Dhananjay', roleKey: 'FLEET_STAFF', email: 'dhananjay@g1mobility.in' },
  { name: 'Dulan Hajong', roleKey: 'RIDER', email: 'rider@g1mobility.in' },
];

export function verifyDemoCredentials(email: string, password: string) {
  const user = DEMO_ACCOUNTS.find(account => account.email === email.trim().toLowerCase());
  if (!user || password !== 'demo-build') throw new ApiError('Invalid account type, email or password', 401);
  return user;
}
