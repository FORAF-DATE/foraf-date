import { useCallback, useEffect, useRef, useState } from 'react'
import { getAppointment, reportPaymentFailure, releaseHold } from '../services/bookingService'
import { cancelPayment, getPaymentOfAppointment, startPayment, type Intent } from '../services/paymentService'
import { BookingError } from '../utils/bookingError'
import { PAYMENT_MESSAGES } from '../utils/paymentMessages'
import { newRequestKey } from '../utils/requestKey'
import type { Hold } from '../types/booking'

export type PaymentStep = 'starting' | 'form' | 'verifying' | 'paid' | 'stopped' | 'over'
export type CardResult = 'accepted' | 'missing' | 'rejected'

const POLL_MILLIS = 2000
/** A hold longer than this can only be the one given after a system failure. */
const KEPT_SECONDS = 15 * 60
const CLOSE_CHECKS = 30

/**
 * A rejected attempt is closed by the server when the gateway tells it, a moment later. Paying again before that would
 * charge an attempt that is about to be cancelled.
 */
async function untilClosed(appointmentId: string, paymentId: string) {
  for (let check = 0; check < CLOSE_CHECKS; check++) {
    const open = await getPaymentOfAppointment(appointmentId).then(
      (found) => found.paymentId === paymentId,
      (failure) => !(failure instanceof BookingError && failure.status === 404))
    if (!open) return
    await new Promise((resolve) => window.setTimeout(resolve, 500))
  }
}

/** Pays a held appointment: opens the attempt, takes the answer of the card and waits for the confirmation. */
export function usePayment(initial: Hold, onSessionLost: () => void) {
  const id = initial.id
  const [step, setStep] = useState<PaymentStep>('starting')
  const [intent, setIntent] = useState<Intent | null>(null)
  const [hold, setHold] = useState(initial)
  const [message, setMessage] = useState('')
  const key = useRef('')

  const stop = useCallback((next: PaymentStep, text: string) => {
    setStep(next)
    setMessage(text)
  }, [])

  /** The server may have changed how long the slot is held. */
  const refresh = useCallback(async () => {
    const requestedAt = { monotonic: performance.now(), wall: Date.now() }
    const found = await getAppointment(id)
    if (found.holdSecondsLeft != null) {
      setHold((current) => ({ ...current, secondsToConfirm: found.holdSecondsLeft ?? 0, requestedAt }))
    }
    return found
  }, [id])

  const start = useCallback(async (notice = '') => {
    setStep('starting')
    setMessage('')
    // One key per attempt: sending the same request twice opens one payment.
    key.current ||= newRequestKey()
    try {
      const opened = await startPayment(id, key.current)
      await refresh().catch(() => undefined)
      setIntent(opened)
      stop('form', notice)
    } catch (failure) {
      key.current = ''
      const status = failure instanceof BookingError ? failure.status : 0
      if (status === 401) return onSessionLost()
      if (status === 403 || status === 404) return stop('stopped', PAYMENT_MESSAGES.denied)
      if (status === 409) {
        const paid = await getPaymentOfAppointment(id).then((found) => found.status === 'PAID', () => false)
        if (paid) {
          // The slot may still be waiting for the server to confirm it: it is followed instead of asking to pay again.
          const waiting = await refresh().then((found) => found.status === 'HELD', () => false)
          return waiting ? stop('verifying', PAYMENT_MESSAGES.verifying) : stop('stopped', PAYMENT_MESSAGES.alreadyPaid)
        }
        const held = await refresh().then((found) => found.status === 'HELD', () => true)
        return held ? stop('stopped', PAYMENT_MESSAGES.unavailable) : stop('over', PAYMENT_MESSAGES.over)
      }
      // Refused when the server can reach payments, which then keeps the slot itself if the gateway failed.
      await reportPaymentFailure(id).catch(() => undefined)
      const kept = await refresh().then((found) => (found.holdSecondsLeft ?? 0) > KEPT_SECONDS, () => false)
      stop('stopped', kept ? PAYMENT_MESSAGES.kept : PAYMENT_MESSAGES.unavailable)
    }
  }, [id, onSessionLost, refresh, stop])

  const started = useRef(false)
  const first = useRef(start)
  useEffect(() => {
    if (started.current) return
    started.current = true
    void first.current()
  }, [])

  useEffect(() => {
    if (step !== 'verifying') return undefined
    const timer = window.setInterval(() => {
      void getAppointment(id).then((found) => {
        if (found.status === 'CONFIRMED') stop('paid', '')
        else if (found.status !== 'HELD') stop('over', PAYMENT_MESSAGES.over)
      }).catch(() => undefined)
    }, POLL_MILLIS)
    return () => window.clearInterval(timer)
  }, [id, step, stop])

  function answered(result: CardResult) {
    if (result === 'accepted') stop('verifying', PAYMENT_MESSAGES.verifying)
    else if (result === 'missing') setMessage(PAYMENT_MESSAGES.missing)
    else {
      key.current = ''
      setStep('starting')
      void untilClosed(id, intent?.payment.paymentId ?? '').then(() => start(PAYMENT_MESSAGES.rejected))
    }
  }

  async function cancel() {
    if (!intent) return
    // Without payments the slot is freed where it is held; the attempt is closed later by the server.
    await cancelPayment(intent.payment.paymentId).catch(() => releaseHold(id).catch(() => undefined))
  }

  return { step, intent, hold, message, sending: () => setMessage(''), answered, cancel, retry: () => void start() }
}
