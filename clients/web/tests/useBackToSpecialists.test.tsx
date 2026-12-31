import { renderHook, waitFor } from '@testing-library/react'
import { beforeEach, expect, it, vi } from 'vitest'
import { useBackToSpecialists } from '../src/hooks/useBackToSpecialists'
import { getSpecialists } from '../src/services/bookingService'
import type { Appointment } from '../src/types/booking'

const navigate = vi.hoisted(() => vi.fn())
vi.mock('react-router-dom', () => ({ useNavigate: () => navigate }))
vi.mock('../src/services/bookingService')

const appointment = { status: 'CANCELLED', serviceId: 's1', specialistId: 'gone' } as Appointment

beforeEach(() => vi.clearAllMocks())

it('goes back to choose another when the specialist of the slot being paid is gone', async () => {
  vi.mocked(getSpecialists).mockResolvedValue([{ id: 'other', fullName: 'Dra. Vera' }])
  renderHook(() => useBackToSpecialists(appointment, true))

  await waitFor(() => expect(navigate).toHaveBeenCalledWith('/bienvenida/reservar', expect.anything()))
})

it('stays when the specialist is still offered', async () => {
  vi.mocked(getSpecialists).mockResolvedValue([{ id: 'gone', fullName: 'Dr. Paz' }])
  renderHook(() => useBackToSpecialists(appointment, true))

  await waitFor(() => expect(getSpecialists).toHaveBeenCalled())
  expect(navigate).not.toHaveBeenCalled()
})

it('stays when the clinic already says why it cancelled', () => {
  renderHook(() => useBackToSpecialists({ ...appointment, clinicCancellation: 'NO_SPECIALIST' }, true))

  expect(getSpecialists).not.toHaveBeenCalled()
})
