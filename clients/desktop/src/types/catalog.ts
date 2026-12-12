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
  /** The standard price of every service; it is never edited per service. */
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

/** The single price every service shows, with who changed it last and when. */
export interface StandardPrice {
  price: number
  updatedBy: string
  updatedAt: string
}
