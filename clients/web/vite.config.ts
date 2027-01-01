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
        '/api/v1/services': {
          target: `http://localhost:${env.SRVC_PORT || '8083'}`,
        },
        '/api/v1/appointments': {
          target: `http://localhost:${env.APPT_PORT || '8084'}`,
        },
        '/api/v1/payments': {
          target: `http://localhost:${env.PAY_PORT || '8085'}`,
        },
        '/api/v1/records': {
          target: `http://localhost:${env.MREC_PORT || '8086'}`,
        },
        '/api/v1/orders': {
          target: `http://localhost:${env.CORD_PORT || '8087'}`,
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
