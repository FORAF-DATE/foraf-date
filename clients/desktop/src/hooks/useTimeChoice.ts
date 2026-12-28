import { useState } from 'react'
import { listServiceSpecialists, listSlots } from '../services/appointmentService'
import { todayInClinic } from '../utils/clinicTime'
import { useRemoteData } from './useRemoteData'

/** The specialist, date and time chosen for a service; free times follow `liveVersion`. */
export function useTimeChoice(serviceId: string, initialSpecialistId: string, liveVersion: number, initialDate = todayInClinic(),
  own: { patientId?: string; appointmentId?: string } = {}) {
  const [specialistId, setSpecialistId] = useState(initialSpecialistId)
  const [date, setDate] = useState(initialDate)
  const [startAt, setStartAt] = useState('')
  const specialists = useRemoteData(
    () => (serviceId ? listServiceSpecialists(serviceId) : Promise.resolve([])), serviceId, liveVersion)
  const slots = useRemoteData(
    () => (serviceId && specialistId && date ? listSlots(specialistId, serviceId, date, own) : Promise.resolve([])),
    `${serviceId}|${specialistId}|${date}|${own.patientId ?? ''}`, liveVersion)
  // A time that is no longer offered cannot stay chosen.
  const offered = slots.state.status === 'ready' && slots.state.data.some((slot) => slot.start === startAt)

  return {
    specialists: specialists.state,
    slots: slots.state,
    specialistId,
    date,
    startAt: offered ? startAt : '',
    chooseSpecialist: (id: string) => { setSpecialistId(id); setStartAt('') },
    chooseDate: (next: string) => { setDate(next); setStartAt('') },
    chooseTime: setStartAt,
  }
}

export type TimeChoice = ReturnType<typeof useTimeChoice>
