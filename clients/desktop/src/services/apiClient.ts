import type { ApiRequest } from '../../electron/apiRoutes'
import { getApiBaseUrl } from '../config/api'
import { ApiConnectionError, ApiProblemError } from '../utils/errors'

/** A call to a microservice; `path` is relative to the API base, for example `services/{id}/status`. */
type ApiCall = ApiRequest

export type NativeResponse = { status: number; body: string }

declare global {
  interface Window {
    staffApi?: { request: (call: ApiCall) => Promise<NativeResponse> }
  }
}

/**
 * Sends a request through the Electron bridge when the app runs inside Electron and with `fetch` in the browser; every
 * client of the services (the staff session and the other microservices) goes through here. A failure to connect
 * becomes an ApiConnectionError.
 */
export async function exchange(bridge: (() => Promise<NativeResponse>) | undefined, browser: () => Promise<Response>): Promise<Response> {
  try {
    if (bridge) {
      const result = await bridge()
      return new Response(result.status === 204 ? null : result.body, { status: result.status })
    }
    return await browser()
  } catch {
    throw new ApiConnectionError()
  }
}

function send(call: ApiCall): Promise<Response> {
  const bridge = window.staffApi
  const hasBody = call.body !== undefined && call.method !== 'GET'
  return exchange(bridge ? () => bridge.request(call) : undefined, () => fetch(`${getApiBaseUrl(call.service)}/${call.path}`, {
    method: call.method,
    credentials: 'include',
    headers: {
      Accept: 'application/json',
      ...(call.method === 'GET' ? {} : { 'X-Session-Request': '1' }),
      ...(hasBody ? { 'Content-Type': 'application/json' } : {}),
    },
    ...(hasBody ? { body: JSON.stringify(call.body) } : {}),
  }))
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
