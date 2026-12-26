import { useState } from 'react'
import { receptionMessage, type ReceptionAction } from '../utils/appointmentErrors'
import { useApiError } from './useApiError'

/** Runs one reception action at a time and keeps its result to show. */
export function useReceptionAction() {
  const describeError = useApiError()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  async function run(action: ReceptionAction, work: () => Promise<unknown>, done: string): Promise<boolean> {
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
      setError(receptionMessage(failure, action))
      return false
    } finally {
      setBusy(false)
    }
  }

  function clear() {
    setError(null)
    setNotice(null)
  }

  return { busy, error, notice, setError, clear, run }
}
