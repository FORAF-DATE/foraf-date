import { readFile } from 'node:fs/promises'
import * as path from 'path'

export const devUrl = process.env.VITE_DEV_SERVER_URL || process.env.ELECTRON_START_URL
export const API_TIMEOUT_MS = 15000

/** Where each microservice lives: the path under the dev server, and the file the build writes with its base URL. */
const API_TARGETS = {
  auth: { devPath: '/api/auth/', configFile: 'auth-api.json' },
  catalog: { devPath: '/api/v1/', configFile: 'catalog-api.json' },
  medp: { devPath: '/api/v1/medical-professionals/', configFile: 'medp-api.json' },
  appointments: { devPath: '/api/v1/appointments/', configFile: 'appointments-api.json' },
  payments: { devPath: '/api/v1/payments/', configFile: 'payments-api.json' },
  records: { devPath: '/api/v1/records/', configFile: 'records-api.json' },
  orders: { devPath: '/api/v1/', configFile: 'orders-api.json' },
} as const

/** Base URL of a microservice: the dev server proxy, or the address written by the build. */
export async function apiBase(service: keyof typeof API_TARGETS): Promise<URL> {
  const target = API_TARGETS[service]
  const base = devUrl
    ? new URL(target.devPath, devUrl)
    : new URL(JSON.parse(await readFile(path.join(__dirname, '../../dist', target.configFile), 'utf8')).replace(/\/+$/, '') + '/')
  if (base.protocol !== 'https:' && !(base.protocol === 'http:' && ['localhost', '127.0.0.1'].includes(base.hostname))) {
    throw new Error('The staff API requires HTTPS outside local development')
  }
  return base
}
