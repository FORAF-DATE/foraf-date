import type { StaffOperation, StaffSignInRequest } from '../../shared/bridge'
import type { StaffSignInResponse } from '../types/staff'
import { getApiBaseUrl } from '../config/api'
import { exchange } from './apiClient'
import { ApiRequestError, codeForStatus } from '../utils/errors'

async function parseErrorResponse(response: Response): Promise<ApiRequestError> {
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

function requestStaff(operation: StaffOperation, payload?: StaffSignInRequest): Promise<Response> {
  const bridge = window.staffSession
  return exchange(bridge ? () => bridge.request(operation, payload) : undefined, () => fetch(`${getApiBaseUrl('auth')}/${operation === 'logout' ? 'logout' : `staff/${operation}`}`, {
    method: operation === 'me' ? 'GET' : 'POST',
    credentials: 'include',
    headers: {
      ...(operation === 'me' ? {} : { 'X-Session-Request': '1' }),
      ...(payload ? { 'Content-Type': 'application/json' } : {}),
    },
    ...(payload ? { body: JSON.stringify(payload) } : {}),
  }))
}

async function readIdentity(response: Response): Promise<StaffSignInResponse> {
  if (!response.ok) throw await parseErrorResponse(response)
  const data: unknown = await response.json()
  if (data !== null && typeof data === 'object'
    && 'username' in data && typeof data.username === 'string'
    && 'role' in data && typeof data.role === 'string') {
    return { username: data.username, role: data.role }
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
