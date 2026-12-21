import { defineConfig } from 'vitest/config'
import { loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '../..', '')

  return {
    base: env.VITE_BASE_PATH || '/',
    plugins: [react()],
    envDir: '../..',
    server: {
      port: 5173,
      proxy: {
        '/api/patients': {
          target: `http://localhost:${env.PATIENTS_PORT || '8081'}`,
        },
        '/api': {
          target: 'http://localhost:8080',
        },
      },
    },
    test: {
      environment: 'jsdom',
      globals: true,
      include: ['tests/**/*.test.tsx'],
      setupFiles: ['tests/setup.ts'],
      testTimeout: 15000,
    },
  }
})
