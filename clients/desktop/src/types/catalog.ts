export interface Specialty {
  id: string
  code: string
  name: string
  description: string | null
  active: boolean
}

export interface CatalogService {
  id: string
  specialtyId: string
  compatibleSpecialtyIds: string[]
  code: string
  name: string
  description: string | null
  durationMinutes: number
  price: number
  requiresPreparation: boolean
  active: boolean
  createdAt: string
  updatedAt: string
}

export interface CompatibleSpecialist {
  id: string
  fullName: string
  specialtyIds: string[]
}

/** The editable fields of a service, as sent to create or replace it. */
export interface ServiceInput {
  specialtyId: string
  compatibleSpecialtyIds: string[]
  code: string
  name: string
  description: string | null
  durationMinutes: number
  price: number
  requiresPreparation: boolean
}
