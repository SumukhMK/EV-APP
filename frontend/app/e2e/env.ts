import { fileURLToPath } from 'node:url';
import { loadEnv } from 'vite';

// Shell/CI settings win over .env.e2e.local. Vite already supplies the loader.
const directory = fileURLToPath(new URL('../', import.meta.url));
for (const [name, value] of Object.entries(loadEnv('e2e', directory, 'E2E_'))) {
  process.env[name] ??= value;
}

export function requiredEnv(name: string): string {
  const value = process.env[name]?.trim();
  if (!value) throw new Error(`Missing ${name}. Set it in the shell or frontend/app/.env.e2e.local; see e2e/README.md.`);
  return value;
}

function httpURL(name: string, fallback: string): string {
  const value = process.env[name]?.trim() || fallback;
  const url = new URL(value);
  if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password || url.search || url.hash) {
    throw new Error(`${name} must be an HTTP(S) URL without credentials, query parameters or a fragment.`);
  }
  return value.replace(/\/+$/, '');
}

export const baseURL = httpURL('E2E_BASE_URL', 'http://localhost:5173');
export const apiURL = httpURL('E2E_API_BASE_URL', 'http://localhost:8080/api/v1');
