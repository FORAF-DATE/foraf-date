import { defineConfig } from 'vitest/config'
import { loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig(({ mode }) => {
  const configured = loadEnv(mode, '../..', 'VITE_').VITE_API_BASE_URL
  const origin = configured?.startsWith('https://') || configured?.startsWith('http://')
    ? configured
    : `http://localhost:8080${configured?.startsWith('/') ? configured : '/api/auth'}`
  const catalogConfigured = loadEnv(mode, '../..', 'VITE_').VITE_CATALOG_API_BASE_URL
  const catalogOrigin = catalogConfigured?.startsWith('https://') || catalogConfigured?.startsWith('http://')
    ? catalogConfigured
    : 'http://localhost:8083/api/v1'
  const medpConfigured = loadEnv(mode, '../..', 'VITE_').VITE_MEDP_API_BASE_URL
  const medpOrigin = medpConfigured?.startsWith('https://') || medpConfigured?.startsWith('http://')
    ? medpConfigured
    : 'http://localhost:8082/api/v1/medical-professionals'
  return {
    plugins: [react(), {
      name: 'desktop-auth-config',
      generateBundle() {
        this.emitFile({ type: 'asset', fileName: 'auth-api.json', source: JSON.stringify(origin) })
        this.emitFile({ type: 'asset', fileName: 'catalog-api.json', source: JSON.stringify(catalogOrigin) })
        this.emitFile({ type: 'asset', fileName: 'medp-api.json', source: JSON.stringify(medpOrigin) })
      },
    }],
    base: './',
    envDir: '../..',
    server: {
      port: 5174,
      // The services only allow the origins of the Web client; the proxy drops the browser Origin so the
      // dev server behaves like the Electron main process, which never sends one.
      proxy: Object.fromEntries([
        ['/api/v1/medical-professionals', 'http://localhost:8082'],
        ['/api/v1/services', 'http://localhost:8083'],
        ['/api/v1/specialties', 'http://localhost:8083'],
        ['/api/v1/catalog', 'http://localhost:8083'],
        ['/api', 'http://localhost:8080'],
      ].map(([path, target]) => [path, {
        target,
        configure: (proxy: { on: (event: 'proxyReq', handler: (request: { removeHeader: (name: string) => void }) => void) => void }) =>
          proxy.on('proxyReq', (request) => request.removeHeader('origin')),
      }])),
    },
    test: {
      environment: 'jsdom',
      globals: true,
      include: ['tests/**/*.test.{ts,tsx}'],
      setupFiles: ['tests/setup.ts'],
      testTimeout: 15000,
    },
  }
})
