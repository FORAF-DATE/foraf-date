import { describe, expect, it } from 'vitest'
import { appointmentStatusLabel } from '../src/utils/appointmentStatus'

describe('appointment status labels', () => {
  // Every status of MS-Appointments (AppointmentStatus).
  it.each(['HELD', 'CONFIRMED', 'CHECKED_IN', 'IN_CONSULTATION', 'COMPLETED', 'CANCELLED', 'EXPIRED', 'NO_SHOW', 'NOT_ATTENDED'])(
    'shows %s in Spanish', (status) => {
      expect(appointmentStatusLabel(status)).not.toBe(status)
    })
})
