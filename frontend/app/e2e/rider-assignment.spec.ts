import { randomInt, randomUUID } from 'node:crypto';
import { test, expect, type APIResponse, type Response } from '@playwright/test';
import { apiURL, requiredEnv } from './env.ts';

async function expectStatus(response: APIResponse | Response, status: number) {
  // Do not log response bodies: login contains tokens and onboarding has personal data.
  expect(response.status(), new URL(response.url()).pathname).toBe(status);
}

function matches(response: Response, path: string, method: string) {
  return response.url().split('?')[0] === `${apiURL}${path}` && response.request().method() === method;
}

test('sign in, onboard a rider, assign a ready vehicle and verify persistence', async ({ page, request }, testInfo) => {
  const email = requiredEnv('E2E_ADMIN_EMAIL');
  const password = requiredEnv('E2E_ADMIN_PASSWORD');
  const unique = randomInt(100_000_000, 1_000_000_000).toString();
  const riderName = `E2E Rider ${unique}`;
  const phone = `9${unique}`;
  const alternatePhone = `8${unique}`;
  const aadhaar = `999${unique}`; // Exactly 12 synthetic digits, not a real identity.
  let riderId = '';
  let headers: Record<string, string> = {};
  let vehicleId = process.env.E2E_READY_VEHICLE?.trim() || '';

  await test.step('check the real backend is reachable', async () => {
    const health = await request.get(new URL('/actuator/health', apiURL).href, { timeout: 10_000 });
    await expectStatus(health, 200);
    expect((await health.json()).status).toBe('UP');
  });

  // Only suppress the introductory tour in this isolated browser. Auth stays real.
  await page.addInitScript(({ account }) => {
    localStorage.setItem('fleetech.tour', JSON.stringify({
      [account]: { version: 1, platformSeen: true, pagesSeen: [], muted: true },
    }));
  }, { account: email });

  await test.step('sign in through the frontend and verify the login API', async () => {
    await page.goto('/login');
    await page.getByRole('tab', { name: 'Staff' }).click();
    await page.getByLabel(/^Email/).fill(email);
    await page.getByLabel(/^Password/).fill(password);
    await expect(page.getByRole('combobox', { name: /Mobility/ })).toHaveText(process.env.E2E_MOBILITY || 'G1 Mobility');
    const loginResponse = page.waitForResponse((response) => matches(response, '/auth/login', 'POST'));
    await page.getByRole('button', { name: 'Sign in', exact: true }).click();
    const response = await loginResponse;
    await expectStatus(response, 200);
    const session = await response.json();
    expect(['FLEET_ADMIN', 'SUPER_ADMIN']).toContain(session.user.role);
    expect(session.accessToken).toEqual(expect.any(String));
    headers = { Authorization: `Bearer ${session.accessToken}` };
    await expect(page).toHaveURL(/\/dashboard$/);
  });

  await test.step('prepare a dedicated ready vehicle or validate the supplied one', async () => {
    if (!vehicleId) {
      const suffix = randomUUID().replaceAll('-', '').toUpperCase();
      vehicleId = `E2E${suffix.slice(0, 12)}`;
      const today = new Intl.DateTimeFormat('en-CA', {
        timeZone: 'Asia/Kolkata', year: 'numeric', month: '2-digit', day: '2-digit',
      }).format(new Date());
      const created = await request.post(`${apiURL}/vehicles`, {
        headers,
        data: { id: vehicleId, chassisNumber: `E2E${suffix.slice(0, 14)}`, model: 'E2E Test Model',
          batteryType: 'LFP', batteryVendor: null, hub: 'E2E Test Hub',
          registrationNumber: null, inductedOn: today },
      });
      await expectStatus(created, 201);
      const ready = await request.post(`${apiURL}/vehicles/${encodeURIComponent(vehicleId)}/transitions`, {
        headers, data: { toState: 'READY_TO_DEPLOY', note: 'Playwright rider assignment fixture' },
      });
      await expectStatus(ready, 200);
    }
    const readyVehicle = await request.get(`${apiURL}/vehicles/${encodeURIComponent(vehicleId)}`, { headers });
    await expectStatus(readyVehicle, 200);
    expect(await readyVehicle.json()).toMatchObject({ id: vehicleId, state: 'READY_TO_DEPLOY', currentRiderId: null });
    testInfo.annotations.push({ type: 'vehicle', description: vehicleId });
  });

  await test.step('onboard the rider through the form', async () => {
    await page.goto('/riders/onboard');
    const identity = page.getByPlaceholder('12 digit Aadhaar number');
    await identity.fill(aadhaar);
    await expect(identity).toHaveValue(aadhaar);
    await page.getByPlaceholder('As on Aadhaar').fill(riderName);
    await page.getByLabel(/Deposit paid/).fill('1000');
    await page.getByPlaceholder('Address as per Aadhaar').fill('12 E2E Test Street');
    await page.getByPlaceholder('10 digit mobile number').fill(phone);
    await page.getByLabel('Same as primary number').check();
    await page.getByPlaceholder('10 digit alternate number').fill(alternatePhone);
    await page.getByPlaceholder('House, street, area').fill('12 E2E Test Street');
    await page.getByRole('combobox', { name: /State/ }).fill('Karnataka');
    await page.getByRole('option', { name: 'Karnataka', exact: true }).click();
    await page.getByRole('combobox', { name: /City/ }).fill('Bengaluru');
    await page.getByRole('option', { name: 'Bengaluru', exact: true }).click();
    await page.getByLabel(/PIN code/).fill('560001');
    await page.getByPlaceholder('Type or pick a platform').fill('Zomato');
    await page.getByRole('combobox', { name: /Weekly plan/ }).fill('500');
    await page.getByRole('combobox', { name: /Deposit plan/ }).fill('3000');
    await page.getByLabel(/Deposit paid/).fill('3000');

    const createdResponse = page.waitForResponse((response) => matches(response, '/riders', 'POST'));
    await page.getByRole('button', { name: 'Onboard rider', exact: true }).click();
    const response = await createdResponse;
    await expectStatus(response, 201);
    const rider = await response.json();
    expect(rider).toMatchObject({ name: riderName, phone, currentVehicleId: null, planAmount: 50_000 });
    expect(typeof rider.id).toBe('string');
    riderId = rider.id;
    testInfo.annotations.push({ type: 'rider', description: riderId });
    await expect(page).toHaveURL((url) => url.pathname === `/riders/${encodeURIComponent(riderId)}`);
    await expect(page.getByRole('heading', { name: new RegExp(riderName) })).toBeVisible();
  });

  await test.step('assign the ready vehicle through the confirmation dialog', async () => {
    await page.goto(`/assignments/assign?riderId=${encodeURIComponent(riderId)}`);
    // The picker paginates at 12 rows; search before selecting.
    await page.getByPlaceholder('Search bike id or model').fill(vehicleId);
    await page.getByRole('radio', { name: `Select ${vehicleId}`, exact: true }).check();
    await page.getByRole('button', { name: 'Assign bike', exact: true }).click();
    const confirmation = page.getByRole('dialog', { name: /^Assign the bike\?/ });
    const assignmentResponse = page.waitForResponse((response) => matches(response, '/assignments/assign', 'POST'));
    await confirmation.getByRole('button', { name: 'Assign bike', exact: true }).click();
    const response = await assignmentResponse;
    await expectStatus(response, 200);
    expect(await response.json()).toMatchObject({ id: riderId, currentVehicleId: vehicleId, status: 'ACTIVE' });
    await expect(page).toHaveURL((url) => url.pathname === `/riders/${encodeURIComponent(riderId)}`);
  });

  await test.step('reload and verify fresh API data on both sides of the assignment', async () => {
    const reloadedResponse = page.waitForResponse((response) => matches(response, `/riders/${encodeURIComponent(riderId)}`, 'GET'));
    await page.reload();
    const response = await reloadedResponse;
    await expectStatus(response, 200);
    expect(await response.json()).toMatchObject({ id: riderId, name: riderName, phone, currentVehicleId: vehicleId });
    await expect(page.getByRole('heading', { name: new RegExp(riderName) })).toBeVisible();
    await expect(page.getByRole('link', { name: 'Open bike record', exact: true }))
      .toHaveAttribute('href', `/vehicles/${encodeURIComponent(vehicleId)}`);
    const vehicle = await request.get(`${apiURL}/vehicles/${encodeURIComponent(vehicleId)}`, { headers });
    await expectStatus(vehicle, 200);
    expect(await vehicle.json()).toMatchObject({ id: vehicleId, state: 'DEPLOYED', currentRiderId: riderId });
    await page.goto(`/vehicles?state=DEPLOYED&q=${encodeURIComponent(vehicleId)}`);
    await expect(page.getByRole('row').filter({ hasText: vehicleId })).toContainText(riderName);
  });
});
