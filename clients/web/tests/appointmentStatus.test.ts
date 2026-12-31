import { describe, expect, it } from 'vitest'
import type { Appointment } from '../src/types/booking'
import { clinicCancellationNotice, needsNewTime, statusLabel } from '../src/utils/appointmentStatus'

describe('appointment status labels', () => {
  // Every status of MS-Appointments (AppointmentStatus).
  it.each(['HELD', 'CONFIRMED', 'CHECKED_IN', 'IN_CONSULTATION', 'COMPLETED', 'CANCELLED', 'EXPIRED', 'NO_SHOW', 'NOT_ATTENDED'])(
    'shows %s in Spanish', (status) => {
      expect(statusLabel(status)).not.toBe(status)
    })
})

describe('what the clinic did to an appointment', () => {
  const appointment = { status: 'CANCELLED', needsReschedule: true } as Appointment

  it('asks for a new time only while the appointment is confirmed', () => {
    expect(needsNewTime(appointment)).toBe(false)
    expect(needsNewTime({ ...appointment, status: 'CONFIRMED' })).toBe(true)
  })

  it('says why the clinic cancelled it, and nothing for any other cancellation', () => {
    expect(clinicCancellationNotice({ ...appointment, clinicCancellation: 'SERVICE_DEACTIVATED' }))
      .toContain('el servicio ya no se ofrece')
    expect(clinicCancellationNotice({ ...appointment, clinicCancellation: 'NO_SPECIALIST' }))
      .toContain('no hay especialistas')
    expect(clinicCancellationNotice(appointment)).toBe('')
  })
})
