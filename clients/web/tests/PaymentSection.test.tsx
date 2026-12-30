import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { ReactNode } from 'react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import PaymentSection from '../src/pages/appointments/PaymentSection'
import { getAppointment, releaseHold, reportPaymentFailure } from '../src/services/bookingService'
import { cancelPayment, getPaymentOfAppointment, startPayment } from '../src/services/paymentService'
import { BookingError } from '../src/utils/bookingError'

const confirmCardPayment = vi.fn()

vi.mock('@stripe/react-stripe-js', () => ({
  Elements: ({ children }: { children: ReactNode }) => <>{children}</>,
  CardElement: () => <div>card fields</div>,
  useStripe: () => ({ confirmCardPayment }),
  useElements: () => ({ getElement: () => ({}) }),
}))
vi.mock('../src/config/stripe', () => ({ stripe: () => Promise.resolve(null) }))
vi.mock('../src/services/bookingService')
vi.mock('../src/services/paymentService')

const hold = { id: 'a1', startAt: '2030-01-02T15:00:00Z', secondsToConfirm: 600,
  requestedAt: { monotonic: performance.now(), wall: Date.now() } }
const found = (status: string, holdSecondsLeft: number | null = 600) =>
  ({ status, holdSecondsLeft, checkInToken: 'token' }) as Awaited<ReturnType<typeof getAppointment>>
const intent = { payment: { paymentId: 'p1', amount: '15.00', currency: 'USD', status: 'PENDING' }, clientSecret: 's' }

const onLeave = vi.fn()
const onPaid = vi.fn()
const show = () => render(<PaymentSection hold={hold} serviceName="Consulta" specialistName="Dra. Vera"
  onSessionLost={vi.fn()} onLeave={onLeave} onPaid={onPaid} onTryAgain={vi.fn()} />)
const pay = async () => userEvent.click(await screen.findByRole('button', { name: 'Pagar' }))

describe('PaymentSection', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(startPayment).mockResolvedValue(intent)
    vi.mocked(getPaymentOfAppointment).mockRejectedValue(new BookingError(404))
    vi.mocked(getAppointment).mockResolvedValue(found('HELD'))
    vi.mocked(reportPaymentFailure).mockResolvedValue()
    confirmCardPayment.mockResolvedValue({})
  })

  it('shows the amount and, hands over the appointment once it is confirmed', async () => {
    show()
    expect(await screen.findByText('Total: 15.00 USD')).toBeTruthy()
    vi.mocked(getAppointment).mockResolvedValue(found('CONFIRMED', null))

    await pay()

    expect(screen.getByText('Estamos verificando tu pago. No vuelvas a pagar.')).toBeTruthy()
    await waitFor(() => expect(onPaid).toHaveBeenCalledTimes(1), { timeout: 5000 })
  })

  it.each([
    ['validation_error', 'Completa los datos de la tarjeta.'],
    ['card_error', 'Tu pago fue rechazado. Intenta con otra tarjeta.'],
  ])('explains a %s and lets the patient pay again', async (type, message) => {
    confirmCardPayment.mockResolvedValue({ error: { type } })
    show()

    await pay()

    expect(await screen.findByText(message)).toBeTruthy()
    expect((screen.getByRole('button', { name: 'Pagar' }) as HTMLButtonElement).disabled).toBe(false)
  })

  it('does not ask to pay again when the connection is lost while paying', async () => {
    confirmCardPayment.mockResolvedValue({ error: { type: 'api_connection_error' } })
    show()

    await pay()

    expect(await screen.findByText('Estamos verificando tu pago. No vuelvas a pagar.')).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Pagar' })).toBeNull()
  })

  it('keeps the slot when payments fail', async () => {
    vi.mocked(startPayment).mockRejectedValue(new BookingError(503))
    vi.mocked(getAppointment).mockResolvedValue(found('HELD', 1800))
    show()

    expect(await screen.findByText('No pudimos procesar tu pago. Te guardamos el horario por 30 minutos.'))
      .toBeTruthy()
    expect(reportPaymentFailure).toHaveBeenCalledWith('a1')
  })

  it('says when the appointment is already paid', async () => {
    vi.mocked(startPayment).mockRejectedValue(new BookingError(409))
    vi.mocked(getPaymentOfAppointment).mockResolvedValue({ ...intent.payment, status: 'PAID' })
    vi.mocked(getAppointment).mockResolvedValue(found('CONFIRMED', null))
    show()

    expect(await screen.findByText('Esta cita ya está pagada.')).toBeTruthy()
  })

  it('follows a paid slot that is not confirmed yet instead of asking to pay again', async () => {
    vi.mocked(startPayment).mockRejectedValue(new BookingError(409))
    vi.mocked(getPaymentOfAppointment).mockResolvedValue({ ...intent.payment, status: 'PAID' })
    show()

    expect(await screen.findByText('Estamos verificando tu pago. No vuelvas a pagar.')).toBeTruthy()
    expect(screen.queryByText('card fields')).toBeNull()
  })

  it('frees the slot even if payments stopped answering', async () => {
    vi.mocked(cancelPayment).mockRejectedValue(new BookingError(503))
    vi.mocked(releaseHold).mockResolvedValue()
    show()

    await userEvent.click(await screen.findByRole('button', { name: 'Cancelar pago' }))

    await waitFor(() => expect(onLeave).toHaveBeenCalled())
    expect(releaseHold).toHaveBeenCalled()
  })

  it('frees the slot when the patient cancels', async () => {
    vi.mocked(cancelPayment).mockResolvedValue(intent.payment)
    show()

    await userEvent.click(await screen.findByRole('button', { name: 'Cancelar pago' }))

    expect(cancelPayment).toHaveBeenCalledWith('p1')
    expect(onLeave).toHaveBeenCalled()
  })
})
