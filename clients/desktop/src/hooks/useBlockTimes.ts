import { useEffect, useState } from 'react'
import { listSpecialtyServices } from '../services/specialistService'
import type { Specialist } from '../types/specialist'
import { blockTimes } from '../utils/blockForm'
import { useClinicHours } from './useClinicHours'

/** The hours offered to block, from the durations of the services the specialist attends. */
export function useBlockTimes(specialist: Specialist): string[] {
  const hours = useClinicHours()
  const [durations, setDurations] = useState<number[]>([])
  const specialtyIds = specialist.specialties.map((specialty) => specialty.id).join(',')
  const serviceIds = specialist.services.map((service) => service.id).join(',')

  useEffect(() => {
    let current = true
    // Without the durations the hours are still offered, every half hour.
    listSpecialtyServices(specialtyIds.split(','))
      .then((services) => {
        const attended = serviceIds === '' ? services : services.filter((service) => serviceIds.includes(service.id))
        if (current) setDurations(attended.map((service) => service.durationMinutes))
      })
      .catch(() => undefined)
    return () => { current = false }
  }, [specialtyIds, serviceIds])

  return blockTimes(durations, hours)
}
