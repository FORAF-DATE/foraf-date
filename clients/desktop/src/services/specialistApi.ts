import type { Specialist, SpecialistInput, SpecialistStatus } from '../types/specialist'
import { apiRequest } from './apiClient'

export function listSpecialists(): Promise<Specialist[]> {
  return apiRequest<Specialist[]>({ service: 'medp', method: 'GET', path: 'specialists' })
}

/** The profile of the signed-in ophthalmologist; it fails with 404 until they register one. */
export function getOwnSpecialist(): Promise<Specialist> {
  return apiRequest<Specialist>({ service: 'medp', method: 'GET', path: 'specialists/me' })
}

export function registerSpecialist(input: SpecialistInput): Promise<Specialist> {
  return apiRequest<Specialist>({ service: 'medp', method: 'POST', path: 'specialists', body: input })
}

export function updateSpecialist(id: string, input: SpecialistInput): Promise<Specialist> {
  return apiRequest<Specialist>({ service: 'medp', method: 'PUT', path: `specialists/${id}`, body: input })
}

export function changeSpecialistStatus(id: string, status: SpecialistStatus): Promise<Specialist> {
  return apiRequest<Specialist>({ service: 'medp', method: 'PATCH', path: `specialists/${id}/status`, body: { status } })
}
