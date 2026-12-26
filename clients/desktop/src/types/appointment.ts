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
}
