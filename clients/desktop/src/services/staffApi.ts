import type { StaffSignInRequest, StaffSignInResponse } from '../types/staff'

export class ApiRequestError extends Error {
  readonly code: string
  readonly field?: string

  constructor(code: string, field?: string) {
    super(code)
    this.name = 'ApiRequestError'
    this.code = code
    this.field = field
  }
}

export const CONNECTION_ERROR_MESSAGE =
  'No pudimos conectar con FORAF-DATE. Revisa tu conexión e inténtalo de nuevo.'

export class ApiConnectionError extends Error {
  constructor() {
    super(CONNECTION_ERROR_MESSAGE)
    this.name = 'ApiConnectionError'
  }
}

const configuredBaseUrl = import.meta.env.VITE_API_BASE_URL

export function getApiBaseUrl(): string {
  if (typeof configuredBaseUrl === 'string' && configuredBaseUrl.trim().length > 0) {
    const trimmed = configuredBaseUrl.trim().replace(/\/+$/, '')
    if (trimmed.startsWith('/') && typeof window !== 'undefined' && window.location.protocol === 'file:') {
      return `http://localhost:8080${trimmed}`
    }
    return trimmed
  }
  if (typeof window !== 'undefined' && window.location.protocol === 'file:') {
    return 'http://localhost:8080/api/auth'
  }
  return '/api/auth'
}

async function parseErrorResponse(response: Response): Promise<ApiRequestError> {
  try {
    const data: unknown = await response.json()
    if (data !== null && typeof data === 'object') {
      const record = data as Record<string, unknown>
      const code = typeof record.code === 'string' ? record.code : 'MALFORMED_REQUEST'
      const field = typeof record.field === 'string' ? record.field : undefined
      return new ApiRequestError(code, field)
    }
  } catch {
    return new ApiRequestError('MALFORMED_REQUEST')
  }
  return new ApiRequestError('MALFORMED_REQUEST')
}

type StaffOperation = 'login' | 'me' | 'logout'
type NativeStaffResponse = { status: number; body: string }

declare global {
  interface Window {
    staffSession?: { request: (operation: StaffOperation, body?: StaffSignInRequest) => Promise<NativeStaffResponse> }
  }
}

async function requestStaff(operation: StaffOperation, payload?: StaffSignInRequest): Promise<Response> {
  try {
    if (window.staffSession) {
      const result = await window.staffSession.request(operation, payload)
      return new Response(result.status === 204 ? null : result.body, { status: result.status })
    }
    return await fetch(`${getApiBaseUrl()}/${operation === 'logout' ? 'logout' : `staff/${operation}`}`, {
      method: operation === 'me' ? 'GET' : 'POST',
      credentials: 'include',
      headers: {
        ...(operation === 'me' ? {} : { 'X-Session-Request': '1' }),
        ...(payload ? { 'Content-Type': 'application/json' } : {}),
      },
      ...(payload ? { body: JSON.stringify(payload) } : {}),
    })
  } catch {
    throw new ApiConnectionError()
  }
}

async function readIdentity(response: Response): Promise<StaffSignInResponse> {
  if (!response.ok) throw await parseErrorResponse(response)
  const data: unknown = await response.json()
  if (data !== null && typeof data === 'object'
    && 'name' in data && typeof data.name === 'string'
    && 'username' in data && typeof data.username === 'string'
    && 'role' in data && typeof data.role === 'string') {
    return { name: data.name, username: data.username, role: data.role }
  }
  throw new ApiRequestError('MALFORMED_REQUEST')
}

export async function signInStaff(request: StaffSignInRequest): Promise<StaffSignInResponse> {
  return readIdentity(await requestStaff('login', request))
}

export async function getCurrentStaff(): Promise<StaffSignInResponse> {
  return readIdentity(await requestStaff('me'))
}

export async function signOut(): Promise<void> {
  const response = await requestStaff('logout')
  if (!response.ok && response.status !== 401) throw await parseErrorResponse(response)
}
