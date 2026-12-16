import { ApiRequestError, apiRequest, apiRequestOk, parseErrorResponse, readUsername, resolveBaseUrl } from './apiClient'
import type {
  PatientMeResponse,
  PatientRegistrationRequest,
  PatientRegistrationResponse,
  PatientSignInRequest,
  PatientSignInResponse,
} from '../types/auth'

export { ApiConnectionError, ApiRequestError, CONNECTION_ERROR_MESSAGE } from './apiClient'

const baseUrl = resolveBaseUrl(import.meta.env.VITE_API_BASE_URL, '/api/auth')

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
): Promise<PatientRegistrationResponse> {
  const username = await postCredentials('/patients/registration', request)
  return { username: username ?? request.username }
}

export async function signInPatient(
  request: PatientSignInRequest,
): Promise<PatientSignInResponse> {
  const username = await postCredentials('/patients/login', request)
  if (username === null) throw new ApiRequestError('MALFORMED_REQUEST')
  return { username }
}

export async function getCurrentPatient(): Promise<PatientMeResponse> {
  const username = await readUsername(await apiRequestOk(`${baseUrl}/patients/me`))
  if (username === null) throw new ApiRequestError('MALFORMED_REQUEST')
  return { username }
}

export async function signOut(): Promise<void> {
  const response = await apiRequest(`${baseUrl}/logout`, { method: 'POST' })
  if (!response.ok && response.status !== 401) throw await parseErrorResponse(response)
}
