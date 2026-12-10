import { defineConfig } from 'vitest/config'
import { loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig(({ mode }) => {
  const configured = loadEnv(mode, '../..', 'VITE_').VITE_API_BASE_URL
  const origin = configured?.startsWith('https://') || configured?.startsWith('http://')
    ? configured
    : `http://localhost:8080${configured?.startsWith('/') ? configured : '/api/auth'}`
  return {
    plugins: [react(), {
      name: 'desktop-auth-config',
      generateBundle() {
        this.emitFile({ type: 'asset', fileName: 'auth-api.json', source: JSON.stringify(origin) })
      },
    }],
    base: './',
    envDir: '../..',
    server: {
      port: 5174,
      proxy: {
        '/api': 'http://localhost:8080',
      },
    },
    test: {
      environment: 'jsdom',
      globals: true,
      include: ['tests/**/*.test.{ts,tsx}'],
      testTimeout: 15000,
    },
  }
})
