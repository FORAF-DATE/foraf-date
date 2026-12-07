import { sessionRequest } from './sessionRequest'
import { ApiConnectionError, ApiRequestError, parseErrorResponse } from './authApi'

const configuredBaseUrl = import.meta.env.VITE_PATIENTS_API_BASE_URL
const baseUrl = (
  typeof configuredBaseUrl === 'string' && configuredBaseUrl.length > 0
    ? configuredBaseUrl
    : '/api/patients'
).replace(/\/+$/, '')

export interface CreatePatientProfile {
  fullName: string
  identificationNumber: string
  birthDate: string
  mobileNumber: string
  contactEmail: string
  address?: string
}

export interface PatientProfile {
  fullName: string
  identificationNumber: string
  birthDate: string
  mobileNumber: string
  contactEmail: string | null
  address: string | null
}

export interface UpdatePatientProfile {
  mobileNumber?: string
  contactEmail?: string | null
  address?: string | null
}

async function requestProfile(path: string, method?: string, body?: object) {
  let response: Response
  try {
    response = await sessionRequest(`${baseUrl}${path}`, {
      headers: {
        ...(body ? { 'Content-Type': 'application/json' } : {}),
      },
      ...(method ? { method } : {}),
      ...(body ? { body: JSON.stringify(body) } : {}),
    })
  } catch {
    throw new ApiConnectionError()
  }
  if (response.status >= 500) throw new ApiConnectionError()
  if (response.status === 401) throw new ApiRequestError('UNAUTHENTICATED')
  if (!response.ok) throw await parseErrorResponse(response)
  return response
}

function isPatientProfile(value: unknown): value is PatientProfile {
  if (value === null || typeof value !== 'object') return false
  const profile = value as Record<string, unknown>
  return typeof profile.fullName === 'string'
    && typeof profile.identificationNumber === 'string'
    && typeof profile.birthDate === 'string'
    && typeof profile.mobileNumber === 'string'
    && (typeof profile.contactEmail === 'string' || profile.contactEmail === null)
    && (typeof profile.address === 'string' || profile.address === null)
}

export async function getPatientProfile(): Promise<PatientProfile | null> {
  try {
    const response = await requestProfile('/me')
    const profile: unknown = await response.json()
    if (response.status === 200 && isPatientProfile(profile)) return profile
    throw new ApiRequestError('MALFORMED_REQUEST')
  } catch (error) {
    if (error instanceof ApiRequestError && error.code === 'PROFILE_NOT_FOUND') return null
    throw error
  }
}

export async function createPatientProfile(profile: CreatePatientProfile): Promise<void> {
  const response = await requestProfile('', 'POST', profile)
  if (response.status !== 201) throw new ApiRequestError('MALFORMED_REQUEST')
}

export async function updatePatientProfile(profile: UpdatePatientProfile): Promise<PatientProfile> {
  const response = await requestProfile('/me', 'PATCH', profile)
  const updated: unknown = await response.json()
  if (response.status === 200 && isPatientProfile(updated)) return updated
  throw new ApiRequestError('MALFORMED_REQUEST')
}
