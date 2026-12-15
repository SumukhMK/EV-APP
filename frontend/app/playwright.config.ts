import { defineConfig, devices } from '@playwright/test';
import { apiURL, baseURL } from './e2e/env.ts';

const frontend = new URL(baseURL);
const external = process.env.E2E_EXTERNAL_FRONTEND === '1';
if (!external && (!['localhost', '127.0.0.1'].includes(frontend.hostname) || frontend.protocol !== 'http:')) {
  throw new Error('For a separately hosted frontend, set E2E_EXTERNAL_FRONTEND=1. See e2e/README.md.');
}

export default defineConfig({
  testDir: './e2e',
  testMatch: '**/*.spec.ts',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  forbidOnly: Boolean(process.env.CI),
  timeout: 90_000,
  expect: { timeout: 15_000 },
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL,
    actionTimeout: 15_000,
    navigationTimeout: 30_000,
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  // A fresh server prevents an already-running mock frontend from being reused.
  webServer: external ? undefined : {
    command: `npm run dev -- --host ${frontend.hostname} --port ${frontend.port || '80'} --strictPort`,
    url: baseURL,
    env: { VITE_API_BASE: apiURL },
    reuseExistingServer: false,
    timeout: 60_000,
  },
});
