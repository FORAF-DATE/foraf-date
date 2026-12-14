export type SpecialistStatus = 'ACTIVE' | 'INACTIVE'

export interface SpecialistSpecialty {
  id: string
  name: string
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
  createdAt: string
  updatedAt: string
}

/** The fields an ophthalmologist fills in; the owning account comes from the session, never from the form. */
export interface SpecialistInput {
  fullName: string
  professionalLicenseNumber: string
  contactEmail: string | null
  specialtyIds: string[]
}

/** A catalog service covered by a specialty. */
export interface OfferedService {
  id: string
  code: string
  name: string
  durationMinutes: number
}
