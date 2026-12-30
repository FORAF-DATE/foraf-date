import { useState } from 'react'
import { paymentMessage, type PaymentAction } from '../utils/paymentErrors'
import { useApiError } from './useApiError'

/** Runs one payment action at a time and keeps its result to show. */
export function usePaymentAction() {
  const describeError = useApiError()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  async function run(action: PaymentAction, work: () => Promise<unknown>, done: string): Promise<boolean> {
    if (busy) return false
    setBusy(true)
    setError(null)
    setNotice(null)
    try {
      await work()
      setNotice(done)
      return true
    } catch (failure) {
      // Sends the user to sign in when the session ended.
      describeError(failure)
      setError(paymentMessage(failure, action))
      return false
    } finally {
      setBusy(false)
    }
  }

  return { busy, error, notice, setError, run }
}
