import { useState } from 'react'
import { cancelAppointment, rescheduleAppointment } from '../services/bookingService'
import { BookingError, bookingMessage } from '../utils/bookingError'

/** Cancels or moves an appointment; `onChanged` receives the message of what was done. */
export function useAppointmentChange(onChanged: (message: string) => void, onSessionLost: () => void,
  deadlineHours: number) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  async function run(change: () => Promise<void>, done: string) {
    if (busy) return
    setBusy(true)
    setError('')
    try {
      await change()
      onChanged(done)
    } catch (failure) {
      if (failure instanceof BookingError && failure.status === 401) onSessionLost()
      else setError(bookingMessage(failure, 'change', deadlineHours))
    } finally {
      setBusy(false)
    }
  }

  return {
    busy,
    error,
    setError,
    cancel: (id: string) => run(() => cancelAppointment(id), 'Tu cita fue cancelada.'),
    reschedule: (id: string, specialistId: string, startAt: string) =>
      run(() => rescheduleAppointment(id, specialistId, startAt), 'Tu cita fue reprogramada.'),
  }
}
