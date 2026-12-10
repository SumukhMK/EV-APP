import { expect, test } from '@playwright/test';
import './env.js';

test('rider signs in to a personal workspace and keeps that role after reload', async ({ page }) => {
  const email = process.env.E2E_RIDER_EMAIL || 'rider@g1mobility.in';
  await page.addInitScript((account) => {
    localStorage.setItem('fleetech.tour', JSON.stringify({
      [account]: { version: 1, platformSeen: true, pagesSeen: [], muted: true },
    }));
  }, email);
  await page.goto('/login');
  await page.getByRole('tab', { name: 'Rider' }).click();
  await page.getByLabel(/^Email/).fill(email);
  await page.getByLabel(/^Password/).fill(process.env.E2E_RIDER_PASSWORD || 'demo-build');
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(page).toHaveURL(/\/rider\/home$/);
  const nav = page.getByRole('navigation');
  for (const label of ['Home', 'My Vehicle', 'Service', 'Payments', 'Profile']) {
    await expect(nav.getByRole('link', { name: label, exact: true })).toBeVisible();
  }
  await expect(nav.getByRole('link', { name: 'Users & roles' })).toHaveCount(0);
  await expect(page.getByText('EY-1025', { exact: true })).toBeVisible();
  await expect(page.getByText('78%', { exact: true })).toBeVisible();
  await expect(page.getByText('18,420 km', { exact: true })).toBeVisible();
  await nav.getByRole('link', { name: 'My Vehicle', exact: true }).click();
  await expect(page.getByText('Assigned vehicle', { exact: true })).toBeVisible();
  await nav.getByRole('link', { name: 'Payments', exact: true }).click();
  await expect(page.getByText('Payment history', { exact: true })).toBeVisible();
  await nav.getByRole('link', { name: 'Service', exact: true }).click();
  await expect(page.getByText('Service tickets', { exact: true })).toBeVisible();
  await nav.getByRole('link', { name: 'Profile', exact: true }).click();
  await page.reload();
  await expect(page.getByText('Personal information', { exact: true })).toBeVisible();
  await page.goto('/users');
  await expect(page.getByText('Not available for your role')).toBeVisible();
});
