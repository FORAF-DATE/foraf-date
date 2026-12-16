import { sessionRequest } from './sessionRequest'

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

/** The configured base URL without trailing slashes, or the proxied path when none is configured. */
export function resolveBaseUrl(configured: unknown, fallback: string): string {
  return (typeof configured === 'string' && configured.length > 0 ? configured : fallback).replace(/\/+$/, '')
}

export async function parseErrorResponse(response: Response): Promise<ApiRequestError> {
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

/** Sends the request and turns a network failure into an `ApiConnectionError`. */
export async function apiRequest(url: string, options?: RequestInit): Promise<Response> {
  try {
    return await sessionRequest(url, options)
  } catch {
    throw new ApiConnectionError()
  }
}

/** Like `apiRequest`, but any non-2xx response is thrown as an `ApiRequestError`. */
export async function apiRequestOk(url: string, options?: RequestInit): Promise<Response> {
  const response = await apiRequest(url, options)
  if (!response.ok) throw await parseErrorResponse(response)
  return response
}

export async function readUsername(response: Response): Promise<string | null> {
  const data: unknown = await response.json()
  if (data !== null && typeof data === 'object' && 'username' in data && typeof data.username === 'string') {
    return data.username
  }
  return null
}
