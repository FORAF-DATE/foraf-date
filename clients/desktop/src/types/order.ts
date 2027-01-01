export type OrderStatus = 'ISSUED' | 'UPLOADED' | 'RETURNED' | 'REVIEWED' | 'CANCELLED'
export type OrderType = 'EXAM' | 'REFERRAL'

export interface OrderFile {
  id: string
  fileName: string
  contentType: string
  sizeBytes: number
}

export interface Order {
  id: string
  appointmentId: string
  patientId: string
  patientName: string
  specialistId: string
  specialistName: string
  type: OrderType
  examCode: string | null
  description: string
  status: OrderStatus
  returnReason: string | null
  cancelReason: string | null
  version: number
  createdAt: string
  files: OrderFile[]
}

export interface NewOrder {
  appointmentId: string
  type: OrderType
  examCode: string | null
  description: string
}
