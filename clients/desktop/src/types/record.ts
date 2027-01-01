export interface PrescriptionItem {
  medication: string
  dose: string
  frequency: string
  duration: string
}

export interface ClinicalContent {
  reason: string
  diagnosis: string
  instructions: string
  privateObservations: string
  prescription: PrescriptionItem[]
}

export interface Addendum {
  id: string
  note: string
  visibleToPatient: boolean
  createdAt: string
}

export interface Consultation {
  id: string
  appointmentId: string
  specialistId: string
  signed: boolean
  signedAt: string | null
  version: number
  content: ClinicalContent
  addenda: Addendum[]
}

export interface RecordedAppointment {
  appointmentId: string
  patientId: string
  specialistId: string
  serviceName: string | null
  specialistName: string | null
  startAt: string
  status: string
}

/** An appointment of the history; `record` is null when there is none the signed-in specialist may read. */
export interface HistoryEntry {
  appointment: RecordedAppointment
  editable: boolean
  record: Consultation | null
}
