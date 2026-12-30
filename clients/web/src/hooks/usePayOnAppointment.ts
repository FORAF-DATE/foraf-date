import { useEffect } from 'react'
import { useNavigate } from 'react-router-dom'
import { PATHS } from '../config/paths'
import type { CatalogService, Hold, Specialist } from '../types/booking'

/** A slot to be paid is paid on its appointment, in «Mis citas»; `keep` stops it from being released on leaving. */
export function usePayOnAppointment(hold: Hold | null, service: CatalogService | null, specialist: Specialist | null,
  from: string, keep: () => void) {
  const navigate = useNavigate()

  useEffect(() => {
    if (!hold?.paymentRequired || !service || !specialist) return
    keep()
    navigate(PATHS.appointments, { state: { fresh: { id: hold.id, service, specialist, from } } })
  }, [hold, service, specialist, from, keep, navigate])
}
