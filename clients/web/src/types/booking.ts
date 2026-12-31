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
  clinicCancellation?: 'SERVICE_DEACTIVATED' | 'NO_SPECIALIST' | null
  changeDeadlineHours: number
  deadlinePassed: boolean
  reschedulesExhausted: boolean
  checkInToken: string | null
  paymentStatus?: string
  /** Only while the slot is held, waiting for its payment. */
  holdSecondsLeft?: number | null
}

export interface Hold {
  id: string
  startAt: string
  secondsToConfirm: number
  paymentRequired?: boolean
  /** Set when the appointment is so soon that it cannot be changed once booked. */
  deadlinePassed?: boolean
  changeDeadlineHours?: number
  /** When the request left, on the monotonic and the wall clock of this device. */
  requestedAt: { monotonic: number; wall: number }
}

/** Where a booking was when its payment opened, to come back to the same times. */
export interface BookingPoint {
  service: CatalogService
  specialist: Specialist
  from: string
}
