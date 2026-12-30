export interface Payment {
  paymentId: string
  amount: string
  currency: string
  status: string
  /** `ONLINE` by card, `COUNTER` in cash at the clinic. */
  method?: string
}

export interface MyPayment extends Payment {
  appointmentId: string
  method: 'ONLINE' | 'COUNTER'
  createdAt: string
  /** After a no-show, until when a refund can be asked for. */
  refundDeadline: string | null
}

/** The payment has one receipt for the charge and, once refunded, one voucher for the refund. */
export type ReceiptType = 'CHARGE' | 'REFUND'

export interface Receipt {
  receiptNumber: string
  issuedAt: string
  appointment: { service: string; specialist: string; startAt: string }
  payment: { amount: string; currency: string; method: string }
}

export interface Verification {
  receiptNumber: string
  type: ReceiptType
  issuedAt: string
  status: 'VALID' | 'REFUNDED'
}
