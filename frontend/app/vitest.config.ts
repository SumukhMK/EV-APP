import react from '@vitejs/plugin-react';
import path from 'node:path';
import { searchForWorkspaceRoot } from 'vite';
import { defineConfig, type Plugin } from 'vitest/config';

/**
 * The app only talks to the live API. In tests, each API facade
 * (src/lib/api/<module>.ts) gets its fixture double instead: its
 * `./<module>.live` import resolves to `./<module>.mock`. Only the facade's
 * import is swapped, so a test that imports a live client directly still gets
 * the real one, and a test that mocks part of a facade fills the rest from the
 * double. src/test/apiDoubles.ts holds each double to its live signatures.
 */
function apiDoubles(): Plugin {
  return {
    name: 'api-doubles',
    enforce: 'pre',
    resolveId(source, importer) {
      if (!importer) return null;
      const facade = /[\\/]src[\\/]lib[\\/]api[\\/](\w+)\.ts$/.exec(importer);
      if (facade && source === `./${facade[1]}.live`) {
        return path.join(path.dirname(importer), `${facade[1]}.mock.ts`);
      }
      return null;
    },
  };
}

/**
 * The safety net BUILD.md's H1 asks for.
 *
 * Kept apart from `vite.config.ts` so the build config stays about shipping and
 * this one stays about checking. jsdom rather than a browser runner: every
 * sweep we care about — contrast, bands, fleet totals, period maths — is a pure
 * computation or a single component, and none of them needs a real paint.
 */
export default defineConfig({
  plugins: [react(), apiDoubles()],
  server: {
    fs: {
      // The fixture PDF generator shares only these printable assets with the server.
      allow: [searchForWorkspaceRoot(import.meta.dirname),
        path.resolve(import.meta.dirname, '../../backend/src/main/resources/receipts')],
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    css: false,
    include: ['src/**/*.{test,spec}.{ts,tsx}'],
    restoreMocks: true,
    /**
     * The suite runs against the fixture doubles (src/test/setup.ts), on
     * every machine, so the API address is pinned empty: a developer's
     * `.env.local` pointing at a local API must not leak into a test run.
     */
    env: { VITE_API_BASE: '' },
  },
});
