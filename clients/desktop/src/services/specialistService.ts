import type { OfferedService, Specialist, SpecialistInput, SpecialistStatus } from '../types/specialist'
import { apiRequest } from './apiClient'

export function listSpecialists(): Promise<Specialist[]> {
  return apiRequest<Specialist[]>({ service: 'medp', method: 'GET', path: 'specialists' })
}

/** The services covered by those specialties; MS-Medical-Professionals asks the catalog for them. */
export function listSpecialtyServices(specialtyIds: string[]): Promise<OfferedService[]> {
  return apiRequest<OfferedService[]>({ service: 'medp', method: 'GET', path: `specialty-services?specialtyIds=${specialtyIds.join(',')}` })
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
