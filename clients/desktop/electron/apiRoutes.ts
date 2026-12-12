/** Microservices the renderer may reach through the main process, and the only calls it may make to each. */
export type ApiService = 'catalog'

export type ApiMethod = 'GET' | 'POST' | 'PUT' | 'PATCH'

export interface ApiRequest {
  service: ApiService
  method: ApiMethod
  path: string
  body?: unknown
}

const UUID = '[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}'

interface Rule {
  method: ApiMethod
  pattern: RegExp
}

/** Paths are relative to the API base of each service (`/api/v1/` for the catalog). */
const RULES: Record<ApiService, Rule[]> = {
  catalog: [
    { method: 'GET', pattern: /^services$/ },
    { method: 'POST', pattern: /^services$/ },
    { method: 'PUT', pattern: new RegExp(`^services/${UUID}$`) },
    { method: 'PATCH', pattern: new RegExp(`^services/${UUID}/status$`) },
    { method: 'GET', pattern: new RegExp(`^services/${UUID}/specialists$`) },
    { method: 'GET', pattern: /^specialties$/ },
  ],
}

export function isApiService(value: unknown): value is ApiService {
  return typeof value === 'string' && Object.hasOwn(RULES, value)
}

/** True only for an allow-listed call, so a compromised renderer cannot use the session for anything else. */
export function isAllowedApiRequest(request: unknown): request is ApiRequest {
  if (request === null || typeof request !== 'object') return false
  const { service, method, path } = request as Record<string, unknown>
  if (!isApiService(service) || typeof method !== 'string' || typeof path !== 'string') return false
  return RULES[service].some((rule) => rule.method === method && rule.pattern.test(path))
}
