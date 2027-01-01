export interface PrescriptionItem {
  medication: string
  dose: string
  frequency: string
  duration: string
}

/** A signed consultation as the patient may read it: no private observations and no internal notes. */
export interface PatientRecord {
  id: string
  appointmentId: string
  appointmentStart: string
  serviceName: string | null
  specialistName: string | null
  signedAt: string
  reason: string
  diagnosis: string
  instructions: string
  prescription: PrescriptionItem[]
  addenda: { id: string; note: string; createdAt: string }[]
}
