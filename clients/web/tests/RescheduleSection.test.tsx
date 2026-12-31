import { render, screen } from '@testing-library/react'
import { beforeEach, expect, it, vi } from 'vitest'
import RescheduleSection from '../src/pages/appointments/RescheduleSection'
import { getAvailability, getSpecialists } from '../src/services/bookingService'
import type { Appointment } from '../src/types/booking'

vi.mock('../src/services/bookingService')
vi.mock('../src/hooks/useAvailabilityNotices')

const appointment = { id: 'a1', serviceId: 's1', specialistId: 'gone' } as Appointment

const show = () => render(<RescheduleSection appointment={appointment} busy={false} error="" onError={vi.fn()}
  onConfirm={vi.fn()} onClose={vi.fn()} onSessionLost={vi.fn()} />)

beforeEach(() => {
  vi.clearAllMocks()
  sessionStorage.clear()
})

it.each([
  [[], 'No hay especialistas para este servicio.'],
  [[{ id: 'other', fullName: 'Dra. Vera' }], 'El especialista de tu cita ya no está disponible. Elige otro.'],
])('offers no times while the specialist of the appointment is not there', async (specialists, message) => {
  vi.mocked(getSpecialists).mockResolvedValue(specialists)
  show()

  expect(await screen.findByText(message)).toBeTruthy()
  expect(screen.queryByText('Nuevo horario')).toBeNull()
  expect(screen.queryByRole('button', { name: 'Confirmar nuevo horario' })).toBeNull()
  expect(getAvailability).not.toHaveBeenCalled()
})
