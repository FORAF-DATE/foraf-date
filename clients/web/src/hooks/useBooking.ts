import { useCallback, useEffect, useRef, useState } from 'react'
import { confirmAppointment, holdSlot, releaseHold } from '../services/bookingService'
import { BookingError, bookingMessage } from '../utils/bookingError'
import { newRequestKey } from '../utils/requestKey'
import type { BookingPoint, CatalogService, Hold, Slot, Specialist } from '../types/booking'

/** The choices of a booking and the hold taken for them. A hold left behind is released. */
export function useBooking(onSessionLost: () => void, onSlotLost: () => void, start?: BookingPoint) {
  const [service, setService] = useState<CatalogService | null>(start?.service ?? null)
  const [specialist, setSpecialist] = useState<Specialist | null>(start?.specialist ?? null)
  const [hold, setHold] = useState<Hold | null>(null)
  const [confirmed, setConfirmed] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const pending = useRef<string | null>(null)
  const key = useRef({ slot: '', value: '' })

  const open = useRef(true)

  useEffect(() => {
    open.current = true
    return () => {
      open.current = false
      if (pending.current) void releaseHold(pending.current).catch(() => undefined)
    }
  }, [])

  function fail(failure: unknown, step: 'hold' | 'confirm') {
    if (failure instanceof BookingError && failure.status === 401) onSessionLost()
    else setError(bookingMessage(failure, step))
  }

  function drop() {
    if (pending.current) void releaseHold(pending.current).catch(() => undefined)
    pending.current = null
    setHold(null)
  }

  function restart(next: CatalogService | null, nextSpecialist: Specialist | null) {
    drop()
    setService(next)
    setSpecialist(nextSpecialist)
    setConfirmed(false)
    setError('')
  }

  /** The slot goes to be paid on its appointment: it is no longer released on leaving. */
  const keep = useCallback(() => {
    pending.current = null
  }, [])

  async function take(slot: Slot) {
    if (!service || !specialist || busy) return
    const slotKey = `${specialist.id}|${slot.start}`
    if (key.current.slot !== slotKey) key.current = { slot: slotKey, value: newRequestKey() }
    setBusy(true)
    setError('')
    try {
      const taken = await holdSlot(service.id, specialist.id, slot.start, key.current.value)
      // The patient left while the slot was being taken.
      if (!open.current) {
        void releaseHold(taken.id).catch(() => undefined)
        return
      }
      pending.current = taken.id
      setHold(taken)
    } catch (failure) {
      fail(failure, 'hold')
      onSlotLost()
    } finally {
      setBusy(false)
    }
  }

  async function confirm() {
    if (!hold || busy) return
    setBusy(true)
    setError('')
    try {
      await confirmAppointment(hold.id)
      pending.current = null
      setConfirmed(true)
    } catch (failure) {
      fail(failure, 'confirm')
      if (failure instanceof BookingError && (failure.status === 422 || failure.status === 409)) {
        key.current.slot = ''
        drop()
        onSlotLost()
      }
    } finally {
      setBusy(false)
    }
  }

  /** Back to the slots, giving this one up. */
  function release() {
    key.current.slot = ''
    drop()
    setError('')
    onSlotLost()
  }

  return { service, specialist, hold, confirmed, error, busy, restart, take, confirm, release, keep }
}
