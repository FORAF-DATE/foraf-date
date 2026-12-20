/** Microservices the renderer may reach through the main process, and the only calls it may make to each. */
export type ApiService = 'auth' | 'catalog' | 'medp'

export type ApiMethod = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'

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

/** Paths are relative to the API base of each service (`/api/auth/` for MS-Auth, `/api/v1/` for the catalog, `/api/v1/medical-professionals/` for medp). */
const RULES: Record<ApiService, Rule[]> = {
  auth: [
    { method: 'POST', pattern: /^staff\/accounts\/list$/ },
    { method: 'POST', pattern: /^staff\/accounts\/[A-Za-z0-9._-]{1,64}\/(disable|enable)$/ },
  ],
  catalog: [
    { method: 'GET', pattern: /^services$/ },
    { method: 'PATCH', pattern: new RegExp(`^services/${UUID}/status$`) },
    { method: 'GET', pattern: new RegExp(`^services/${UUID}/specialists$`) },
    { method: 'GET', pattern: /^specialties$/ },
    { method: 'GET', pattern: /^catalog\/price$/ },
    { method: 'PUT', pattern: /^catalog\/price$/ },
  ],
  medp: [
    { method: 'GET', pattern: /^specialists$/ },
    { method: 'GET', pattern: new RegExp(`^specialty-services\\?specialtyIds=${UUID}(,${UUID})*$`) },
    { method: 'GET', pattern: /^specialists\/me$/ },
    { method: 'POST', pattern: /^specialists$/ },
    { method: 'PUT', pattern: new RegExp(`^specialists/${UUID}$`) },
    { method: 'PATCH', pattern: new RegExp(`^specialists/${UUID}/status$`) },
    { method: 'GET', pattern: new RegExp(`^specialists/${UUID}/schedules$`) },
    { method: 'PUT', pattern: new RegExp(`^specialists/${UUID}/schedules$`) },
    { method: 'GET', pattern: new RegExp(`^specialists/${UUID}/blocks$`) },
    { method: 'POST', pattern: new RegExp(`^specialists/${UUID}/blocks$`) },
    { method: 'DELETE', pattern: new RegExp(`^specialists/${UUID}/blocks/${UUID}$`) },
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
