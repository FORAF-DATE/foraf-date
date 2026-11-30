import { defineConfig } from 'vitest/config'
import { loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig(({ mode }) => ({
  plugins: [react()],
  envDir: '../..',
  server: {
    port: 5173,
    proxy: {
      '/api/patients': {
        target: `http://localhost:${loadEnv(mode, '../..', 'PATIENTS_').PATIENTS_PORT || '8081'}`,
        changeOrigin: true,
      },
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    include: ['tests/**/*.test.tsx'],
    testTimeout: 15000,
  },
}))
