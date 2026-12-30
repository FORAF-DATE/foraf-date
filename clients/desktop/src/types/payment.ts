export type PaymentMethod = 'ONLINE' | 'COUNTER'

export interface Movement {
  paymentId: string
  patientName: string | null
  type: 'CHARGE' | 'REFUND'
  method: PaymentMethod
  amount: string
  currency: string
  createdAt: string
}

export interface Totals {
  collected: string
  refunded: string
  balance: string
}

export interface DailyClosing {
  date: string
  cash: Totals
  online: Totals
  total: Totals
}

export interface DeskRefund {
  paymentId: string
  amount: string
  currency: string
  /** False while the administrator has not authorized it: it cannot be delivered yet. */
  authorized: boolean
}

export interface DeskRefunds {
  patientName: string | null
  refunds: DeskRefund[]
}

export interface PendingAuthorization {
  paymentId: string
  patientName: string | null
  amount: string
  currency: string
  method: PaymentMethod
  appointmentAt: string
  deadline: string
}
