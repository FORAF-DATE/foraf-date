import type { ApiRequest } from '../../electron/apiRoutes'
import { ApiConnectionError } from './staffApi'

/** A call to a microservice; `path` is relative to the API base, for example `services/{id}/status`. */
export type ApiCall = ApiRequest

type NativeApiResponse = { status: number; body: string }

declare global {
  interface Window {
    staffApi?: { request: (call: ApiCall) => Promise<NativeApiResponse> }
  }
}

/** An error response of a microservice (RFC 7807 `ProblemDetail`). */
export class ApiProblemError extends Error {
  readonly status: number
  readonly detail: string | undefined
  /** The error code of MS-Auth, which answers with `{ code, field }` instead of a problem detail. */
  readonly code: string | undefined

  constructor(status: number, detail?: string, code?: string) {
    super(detail ?? code ?? `HTTP ${status}`)
    this.name = 'ApiProblemError'
    this.status = status
    this.detail = detail
    this.code = code
  }
}

const BASE_URLS = {
  auth: { configured: import.meta.env.VITE_API_BASE_URL, local: 'http://localhost:8080/api/auth', proxied: '/api/auth' },
  catalog: { configured: import.meta.env.VITE_CATALOG_API_BASE_URL, local: 'http://localhost:8083/api/v1', proxied: '/api/v1' },
  medp: {
    configured: import.meta.env.VITE_MEDP_API_BASE_URL,
    local: 'http://localhost:8082/api/v1/medical-professionals',
    proxied: '/api/v1/medical-professionals',
  },
} as const

/** Base URL used when the renderer runs without the Electron bridge (browser development). */
export function getApiBaseUrl(service: ApiCall['service']): string {
  const { configured, local, proxied } = BASE_URLS[service]
  if (typeof configured === 'string' && configured.trim().length > 0) {
    return configured.trim().replace(/\/+$/, '')
  }
  if (typeof window !== 'undefined' && window.location.protocol === 'file:') return local
  return proxied
}

async function send(call: ApiCall): Promise<Response> {
  try {
    if (window.staffApi) {
      const result = await window.staffApi.request(call)
      return new Response(result.status === 204 ? null : result.body, { status: result.status })
    }
    const hasBody = call.body !== undefined && call.method !== 'GET'
    return await fetch(`${getApiBaseUrl(call.service)}/${call.path}`, {
      method: call.method,
      credentials: 'include',
      headers: {
        Accept: 'application/json',
        ...(call.method === 'GET' ? {} : { 'X-Session-Request': '1' }),
        ...(hasBody ? { 'Content-Type': 'application/json' } : {}),
      },
      ...(hasBody ? { body: JSON.stringify(call.body) } : {}),
    })
  } catch {
    throw new ApiConnectionError()
  }
}

async function readProblem(response: Response): Promise<ApiProblemError> {
  try {
    const data: unknown = await response.json()
    if (data !== null && typeof data === 'object' && 'detail' in data && typeof data.detail === 'string') {
      return new ApiProblemError(response.status, data.detail)
    }
    if (data !== null && typeof data === 'object' && 'code' in data && typeof data.code === 'string') {
      return new ApiProblemError(response.status, undefined, data.code)
    }
  } catch {
    // The body is not JSON: only the status is known.
  }
  return new ApiProblemError(response.status)
}

/** Calls a microservice through the signed-in staff session and returns the parsed JSON body. */
export async function apiRequest<T>(call: ApiCall): Promise<T> {
  const response = await send(call)
  if (!response.ok) throw await readProblem(response)
  try {
    return (await response.json()) as T
  } catch {
    throw new ApiProblemError(response.status)
  }
}
