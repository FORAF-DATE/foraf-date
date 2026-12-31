export interface PatientMatch {
  patientId: string
  fullName: string
  identificationNumber: string
}

export interface AppointmentSpecialist {
  id: string
  fullName: string
}

export interface Slot {
  start: string
  end: string
}

export interface BoardAppointment {
  id: string
  patientName: string | null
  specialistId: string
  specialistName: string | null
  serviceId: string
  serviceName: string | null
  startAt: string
  status: string
  needsReschedule: boolean
  clinicCancellation?: 'SERVICE_DEACTIVATED' | 'NO_SPECIALIST' | null
}

export interface AppointmentRules {
  holdMinutes: number
  minimumNoticeMinutes: number
  bookingHorizonDays: number
  changeDeadlineHours: number
  maximumReschedules: number
  checkInOpensMinutes: number
  checkInClosesMinutes: number
}

export interface FlaggedAppointment {
  id: string
  patientName: string | null
  specialistId: string
  specialistName: string | null
  serviceName: string | null
  startAt: string
  serviceId: string
}
