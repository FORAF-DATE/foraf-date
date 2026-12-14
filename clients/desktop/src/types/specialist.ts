export type SpecialistStatus = 'ACTIVE' | 'INACTIVE'

export interface SpecialistSpecialty {
  id: string
  name: string
}

/** {@code name} is null when the catalog no longer offers the service or could not be asked. */
export interface SpecialistService {
  id: string
  name: string | null
}

/** A specialist profile as MS-MedicalProfessionals returns it. */
export interface Specialist {
  id: string
  authUserId: string
  fullName: string
  professionalLicenseNumber: string
  contactEmail: string | null
  status: SpecialistStatus
  specialties: SpecialistSpecialty[]
  /** The services the specialist chose to attend; empty means every service of their specialties. */
  services: SpecialistService[]
  createdAt: string
  updatedAt: string
}

/** The fields an ophthalmologist fills in; the owning account comes from the session, never from the form. */
export interface SpecialistInput {
  fullName: string
  professionalLicenseNumber: string
  contactEmail: string | null
  specialtyIds: string[]
  /** Left out to keep the stored selection. */
  serviceIds?: string[]
}

/** A catalog service covered by a specialty. */
export interface OfferedService {
  id: string
  code: string
  name: string
  durationMinutes: number
}
