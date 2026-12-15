import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  // The app only talks to a real API. Without an address it would send every
  // request to its own host and show a sign-in page that can never succeed,
  // so a dev server or build with no VITE_API_BASE stops here instead.
  // Tests run through vitest.config.ts and never read this file.
  const apiBase = loadEnv(mode, process.cwd(), 'VITE_').VITE_API_BASE?.trim()
  if (!apiBase) {
    throw new Error(
      'VITE_API_BASE is not set. Point it at the API, e.g. ' +
        'VITE_API_BASE=http://localhost:8080/api/v1 in frontend/app/.env.local (see .env.example).',
    )
  }
  return { plugins: [react()] }
})
