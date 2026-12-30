import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, expect, it, vi } from 'vitest'
import AppointmentDetail from '../src/pages/appointments/AppointmentDetail'
import { getPaymentOfAppointment } from '../src/services/paymentService'
import type { Appointment } from '../src/types/booking'

vi.mock('../src/services/paymentService')

const appointment = { id: 'a1', serviceName: 'Consulta', specialistName: 'Dra. Vera', startAt: '2030-01-02T15:00:00Z',
  status: 'CONFIRMED', paymentStatus: 'PAID', needsReschedule: false } as Appointment

const show = (method: string) => {
  vi.mocked(getPaymentOfAppointment).mockResolvedValue({ paymentId: 'p1', amount: '15.00', currency: 'USD',
    status: 'PAID', method })
  render(<MemoryRouter><AppointmentDetail appointment={appointment} rescheduling={false} onBack={vi.fn()}
    onChanged={vi.fn()} onSessionLost={vi.fn()} /></MemoryRouter>)
}

beforeEach(() => vi.clearAllMocks())

it('says that an appointment paid in cash was made at the clinic', async () => {
  show('COUNTER')

  expect(await screen.findByText('Pago: Pagada en la clínica')).toBeTruthy()
  expect(screen.getByText('Cita generada en la clínica')).toBeTruthy()
})

it('only says how an appointment paid online was paid', async () => {
  show('ONLINE')

  expect(await screen.findByText('Pago: Pagada en línea')).toBeTruthy()
  expect(screen.queryByText('Cita generada en la clínica')).toBeNull()
})
