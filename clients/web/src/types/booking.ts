export interface CatalogService {
  id: string
  name: string
  description: string | null
}

export interface Specialist {
  id: string
  fullName: string
}

export interface Slot {
  start: string
  end: string
}

export interface Hold {
  id: string
  startAt: string
  holdExpiresAt: string
}
