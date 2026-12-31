import { describe, expect, it } from 'vitest'
import { statusLabel } from '../src/utils/appointmentStatus'

describe('appointment status labels', () => {
  // Every status of MS-Appointments (AppointmentStatus).
  it.each(['HELD', 'CONFIRMED', 'CHECKED_IN', 'IN_CONSULTATION', 'COMPLETED', 'CANCELLED', 'EXPIRED', 'NO_SHOW', 'NOT_ATTENDED'])(
    'shows %s in Spanish', (status) => {
      expect(statusLabel(status)).not.toBe(status)
    })
})
