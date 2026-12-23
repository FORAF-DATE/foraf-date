import { apiRequest, apiRequestOk, parseErrorResponse, resolveBaseUrl } from './apiClient'
import { ApiRequestError } from '../utils/apiErrors'
import type { PatientIdentity, PatientRegistrationRequest, PatientSignInRequest } from '../types/auth'

const baseUrl = resolveBaseUrl(import.meta.env.VITE_API_BASE_URL, '/api/auth')

async function readUsername(response: Response): Promise<string | null> {
  const data: unknown = await response.json()
  if (data !== null && typeof data === 'object' && 'username' in data && typeof data.username === 'string') {
    return data.username
  }
  return null
}

async function postCredentials(path: string, body: object): Promise<string | null> {
  const response = await apiRequestOk(`${baseUrl}${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  return readUsername(response)
}

export async function registerPatient(
  request: PatientRegistrationRequest,
): Promise<PatientIdentity> {
  const username = await postCredentials('/patients/registration', request)
  return { username: username ?? request.username }
}

export async function signInPatient(
  request: PatientSignInRequest,
): Promise<PatientIdentity> {
  const username = await postCredentials('/patients/login', request)
  if (username === null) throw new ApiRequestError('MALFORMED_REQUEST')
  return { username }
}

export async function getCurrentPatient(): Promise<PatientIdentity> {
  const username = await readUsername(await apiRequestOk(`${baseUrl}/patients/me`))
  if (username === null) throw new ApiRequestError('MALFORMED_REQUEST')
  return { username }
}

export async function signOut(): Promise<void> {
  const response = await apiRequest(`${baseUrl}/logout`, { method: 'POST' })
  if (!response.ok && response.status !== 401) throw await parseErrorResponse(response)
}
