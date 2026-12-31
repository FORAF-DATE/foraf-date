import { useEffect } from 'react'
import { useNavigate } from 'react-router-dom'
import { PATHS } from '../config/paths'
import { getSpecialists } from '../services/bookingService'
import { todayInClinic } from '../utils/clinicTime'
import type { Appointment } from '../types/booking'

/**
 * A slot lost while it was being paid because its specialist is gone, with others left: the patient goes back to choose
 * one. «Reservar cita» says why. Nothing was charged.
 */
export function useBackToSpecialists(appointment: Appointment, wasHeld: boolean) {
  const navigate = useNavigate()
  const { status, clinicCancellation, serviceId, serviceName, specialistId, specialistName } = appointment
  // With nobody left the clinic cancels it, and the appointment itself says so.
  const lost = wasHeld && status === 'CANCELLED' && !clinicCancellation

  useEffect(() => {
    if (!lost) return undefined
    let active = true
    getSpecialists(serviceId).then((offered) => {
      if (!active || offered.some(({ id }) => id === specialistId)) return
      const back = {
        service: { id: serviceId, name: serviceName, description: '' },
        specialist: { id: specialistId, fullName: specialistName },
        from: todayInClinic(),
      }
      navigate(PATHS.booking, { replace: true, state: { back } })
    }).catch(() => undefined)
    return () => { active = false }
  }, [lost, serviceId, serviceName, specialistId, specialistName, navigate])
}
