import type { ApiRequest } from '../../shared/bridge'

/** The base URL of each microservice, written only here. */
const BASE_URLS = {
  auth: { configured: import.meta.env.VITE_API_BASE_URL, local: 'http://localhost:8080/api/auth', proxied: '/api/auth' },
  catalog: { configured: import.meta.env.VITE_CATALOG_API_BASE_URL, local: 'http://localhost:8083/api/v1', proxied: '/api/v1' },
  medp: {
    configured: import.meta.env.VITE_MEDP_API_BASE_URL,
    local: 'http://localhost:8082/api/v1/medical-professionals',
    proxied: '/api/v1/medical-professionals',
  },
  appointments: {
    configured: import.meta.env.VITE_APPOINTMENTS_API_BASE_URL,
    local: 'http://localhost:8084/api/v1/appointments',
    proxied: '/api/v1/appointments',
  },
  payments: {
    configured: import.meta.env.VITE_PAYMENTS_API_BASE_URL,
    local: 'http://localhost:8085/api/v1/payments',
    proxied: '/api/v1/payments',
  },
  records: {
    configured: import.meta.env.VITE_RECORDS_API_BASE_URL,
    local: 'http://localhost:8086/api/v1/records',
    proxied: '/api/v1/records',
  },
  orders: {
    configured: import.meta.env.VITE_ORDERS_API_BASE_URL,
    local: 'http://localhost:8087/api/v1',
    proxied: '/api/v1',
  },
} as const

/** Base URL used when the renderer runs without the Electron bridge (browser development). */
export function getApiBaseUrl(service: ApiRequest['service']): string {
  const { configured, local, proxied } = BASE_URLS[service]
  if (typeof configured === 'string' && configured.trim().length > 0) {
    return configured.trim().replace(/\/+$/, '')
  }
  if (typeof window !== 'undefined' && window.location.protocol === 'file:') return local
  return proxied
}
