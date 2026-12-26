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

export interface Appointment {
  id: string
  specialistId: string
  specialistName: string
  serviceId: string
  serviceName: string
  startAt: string
  endAt: string
  status: string
  needsReschedule: boolean
  checkInToken: string | null
}

export interface Hold {
  id: string
  startAt: string
  holdExpiresAt: string
}
