export type OrderStatus = 'ISSUED' | 'UPLOADED' | 'RETURNED' | 'REVIEWED' | 'CANCELLED'

export interface OrderFile {
  id: string
  fileName: string
  contentType: string
  sizeBytes: number
}

export interface PatientOrder {
  id: string
  type: 'EXAM' | 'REFERRAL'
  examCode: string | null
  description: string
  status: OrderStatus
  specialistName: string
  returnReason: string | null
  cancelReason: string | null
  createdAt: string
  files: OrderFile[]
}

/** What anyone holding the code of an order may learn. */
export interface OrderCheck {
  type: 'EXAM' | 'REFERRAL'
  issuedAt: string
  ophthalmologist: string
  patientInitials: string
  cancelled: boolean
}
