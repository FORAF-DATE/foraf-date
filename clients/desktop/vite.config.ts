import { defineConfig } from 'vitest/config'
import { loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

/** The configured base URL when it is absolute, or the local fallback when it is missing or a relative path. */
function resolveOrigin(configured: string | undefined, fallback: string): string {
  return configured?.startsWith('https://') || configured?.startsWith('http://') ? configured : fallback
}

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '../..', 'VITE_')
  const origin = resolveOrigin(
    env.VITE_API_BASE_URL,
    `http://localhost:8080${env.VITE_API_BASE_URL?.startsWith('/') ? env.VITE_API_BASE_URL : '/api/auth'}`,
  )
  const catalogOrigin = resolveOrigin(env.VITE_CATALOG_API_BASE_URL, 'http://localhost:8083/api/v1')
  const medpOrigin = resolveOrigin(env.VITE_MEDP_API_BASE_URL, 'http://localhost:8082/api/v1/medical-professionals')
  const appointmentsOrigin = resolveOrigin(env.VITE_APPOINTMENTS_API_BASE_URL, 'http://localhost:8084/api/v1/appointments')
  const paymentsOrigin = resolveOrigin(env.VITE_PAYMENTS_API_BASE_URL, 'http://localhost:8085/api/v1/payments')
  const recordsOrigin = resolveOrigin(env.VITE_RECORDS_API_BASE_URL, 'http://localhost:8086/api/v1/records')
  const ordersOrigin = resolveOrigin(env.VITE_ORDERS_API_BASE_URL, 'http://localhost:8087/api/v1')
  return {
    plugins: [react(), {
      name: 'desktop-auth-config',
      generateBundle() {
        this.emitFile({ type: 'asset', fileName: 'auth-api.json', source: JSON.stringify(origin) })
        this.emitFile({ type: 'asset', fileName: 'catalog-api.json', source: JSON.stringify(catalogOrigin) })
        this.emitFile({ type: 'asset', fileName: 'medp-api.json', source: JSON.stringify(medpOrigin) })
        this.emitFile({ type: 'asset', fileName: 'appointments-api.json', source: JSON.stringify(appointmentsOrigin) })
        this.emitFile({ type: 'asset', fileName: 'payments-api.json', source: JSON.stringify(paymentsOrigin) })
        this.emitFile({ type: 'asset', fileName: 'records-api.json', source: JSON.stringify(recordsOrigin) })
        this.emitFile({ type: 'asset', fileName: 'orders-api.json', source: JSON.stringify(ordersOrigin) })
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
        ['/api/v1/appointments', 'http://localhost:8084'],
        ['/api/v1/payments', 'http://localhost:8085'],
        ['/api/v1/records', 'http://localhost:8086'],
        ['/api/v1/orders', 'http://localhost:8087'],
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
