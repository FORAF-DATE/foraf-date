export type ApiField = 'username' | 'password' | 'passwordConfirmation'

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

export interface PatientRegistrationRequest {
  username: string
  password: string
  passwordConfirmation: string
}

export interface PatientRegistrationResponse {
  username: string
}

const configuredBaseUrl = import.meta.env.VITE_API_BASE_URL
const baseUrl = (
  typeof configuredBaseUrl === 'string' && configuredBaseUrl.length > 0
    ? configuredBaseUrl
    : '/api/auth'
).replace(/\/+$/, '')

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

export async function registerPatient(
  request: PatientRegistrationRequest,
): Promise<PatientRegistrationResponse> {
  let response: Response
  try {
    response = await fetch(`${baseUrl}/patients/registration`, {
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
    'username' in data &&
    typeof data.username === 'string'
  ) {
    return { username: data.username }
  }
  return { username: request.username }
}

export interface PatientSignInRequest {
  username: string
  password: string
}

export interface PatientSignInResponse {
  token: string
  username: string
}

export interface PatientMeResponse {
  username: string
}

export async function signInPatient(
  request: PatientSignInRequest,
): Promise<PatientSignInResponse> {
  let response: Response
  try {
    response = await fetch(`${baseUrl}/patients/login`, {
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
    'username' in data &&
    typeof data.username === 'string'
  ) {
    return { token: data.token, username: data.username }
  }
  throw new ApiRequestError('MALFORMED_REQUEST')
}

export async function getCurrentPatient(token: string): Promise<PatientMeResponse> {
  let response: Response
  try {
    response = await fetch(`${baseUrl}/patients/me`, {
      headers: { Authorization: `Bearer ${token}` },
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
    'username' in data &&
    typeof data.username === 'string'
  ) {
    return { username: data.username }
  }
  throw new ApiRequestError('MALFORMED_REQUEST')
}

export async function signOut(token: string): Promise<void> {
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
