export type StaffSignInField = 'username' | 'password'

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

export interface StaffSignInRequest {
  username: string
  password: string
}

export interface StaffSignInResponse {
  token: string
  name: string
  username: string
  role: string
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

export async function signInStaff(request: StaffSignInRequest): Promise<StaffSignInResponse> {
  const baseUrl = getApiBaseUrl()
  let response: Response
  try {
    response = await fetch(`${baseUrl}/staff/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(request),
    })
  } catch {
    throw new ApiConnectionError()
  }

  if (!response.ok) {
    throw await parseErrorResponse(response)
  }

  const data: unknown = await response.json()
  if (
    data !== null &&
    typeof data === 'object' &&
    'token' in data &&
    typeof data.token === 'string' &&
    'name' in data &&
    typeof data.name === 'string' &&
    'username' in data &&
    typeof data.username === 'string' &&
    'role' in data &&
    typeof data.role === 'string'
  ) {
    return {
      token: data.token,
      name: data.name,
      username: data.username,
      role: data.role,
    }
  }
  throw new ApiRequestError('MALFORMED_REQUEST')
}

export async function signOut(token: string): Promise<void> {
  const baseUrl = getApiBaseUrl()
  let response: Response
  try {
    response = await fetch(`${baseUrl}/logout`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}` },
    })
  } catch {
    throw new ApiConnectionError()
  }

  if (!response.ok) {
    throw await parseErrorResponse(response)
  }
}
