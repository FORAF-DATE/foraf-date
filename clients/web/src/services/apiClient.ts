import { sessionRequest } from './sessionRequest'
import { ApiConnectionError, ApiRequestError, codeForStatus } from '../utils/apiErrors'

/** The configured base URL without trailing slashes, or the proxied path when none is configured. */
export function resolveBaseUrl(configured: unknown, fallback: string): string {
  return (typeof configured === 'string' && configured.length > 0 ? configured : fallback).replace(/\/+$/, '')
}

export async function parseErrorResponse(response: Response): Promise<ApiRequestError> {
  try {
    const data: unknown = await response.json()
    if (data !== null && typeof data === 'object') {
      const record = data as Record<string, unknown>
      const code = typeof record.code === 'string' ? record.code : codeForStatus(response.status)
      const field = typeof record.field === 'string' ? record.field : undefined
      return new ApiRequestError(code, field)
    }
  } catch {
    return new ApiRequestError(codeForStatus(response.status))
  }
  return new ApiRequestError(codeForStatus(response.status))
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
