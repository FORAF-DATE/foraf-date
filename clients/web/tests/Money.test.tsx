import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import MoneyPage from '../src/pages/money/MoneyPage'
import VerifyPage from '../src/pages/money/VerifyPage'
import { getMyAppointments } from '../src/services/bookingService'
import { downloadReceipt, getMyPayments, getReceipt, verifyReceipt } from '../src/services/paymentService'
import { BookingError } from '../src/utils/bookingError'
import { moneyStatus } from '../src/utils/moneyStatus'
import type { MyPayment } from '../src/types/payment'

vi.mock('../src/services/bookingService')
vi.mock('../src/services/paymentService')

const paid: MyPayment = { paymentId: 'p1', appointmentId: 'a1', amount: '15.00', currency: 'USD', method: 'ONLINE',
  status: 'PAID', createdAt: '2030-01-01T15:00:00Z', refundDeadline: null }
const receipt = { receiptNumber: 'PAY-000001', issuedAt: '2030-01-01T15:00:00Z',
  appointment: { service: 'Consulta', specialist: 'Dra. Vera', startAt: '2030-01-02T15:00:00Z' },
  payment: { amount: '15.00', currency: 'USD', method: 'ONLINE' } }

const show = () => render(<MemoryRouter><MoneyPage /></MemoryRouter>)
const open = async () => userEvent.click(await screen.findByRole('button', { name: 'Comprobante' }))

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(getMyPayments).mockResolvedValue([paid])
  vi.mocked(getMyAppointments).mockResolvedValue([{ id: 'a1', serviceName: 'Consulta',
    startAt: '2030-01-02T15:00:00Z' } as Awaited<ReturnType<typeof getMyAppointments>>[number]])
  vi.mocked(getReceipt).mockResolvedValue(receipt)
  vi.mocked(downloadReceipt).mockResolvedValue()
})

describe('what happened with the money', () => {
  const now = new Date('2030-01-05T00:00:00Z')

  it.each([
    [{}, 'Pagado en línea', undefined],
    [{ method: 'COUNTER' }, 'Pagado en la clínica', undefined],
    [{ status: 'REFUNDED', method: 'COUNTER' }, 'Reembolsado en la clínica', undefined],
    [{ status: 'REFUND_PENDING' }, 'Reembolso en proceso', undefined],
    [{ status: 'REFUND_PENDING', method: 'COUNTER' }, 'Reembolso en proceso', 'Acércate a recepción con tu cédula.'],
    [{ status: 'REFUNDED' }, 'Reembolsado a tu tarjeta', undefined],
    [{ refundDeadline: '2030-01-06T00:00:00Z' }, 'Pagado en línea',
      'Tienes 3 días para solicitar el reembolso con el administrador.'],
    [{ refundDeadline: '2030-01-04T00:00:00Z' }, 'Pagado en línea', 'El plazo para solicitar el reembolso terminó.'],
    [{ status: 'FORFEITED' }, 'Pagado en línea', 'El plazo para solicitar el reembolso terminó.'],
  ])('%o', (change, label, hint) => {
    expect(moneyStatus({ ...paid, ...change } as MyPayment, now)).toEqual(hint ? { label, hint } : { label })
  })
})

describe('MoneyPage', () => {
  it('lists only the payments that moved money, with their service', async () => {
    vi.mocked(getMyPayments).mockResolvedValue([paid, { ...paid, paymentId: 'p2', status: 'PENDING' },
      { ...paid, paymentId: 'p3', status: 'CANCELLED' }])
    show()

    expect(await screen.findByText('Consulta')).toBeTruthy()
    expect(screen.getAllByRole('button', { name: 'Comprobante' })).toHaveLength(1)
    expect(screen.queryByRole('button', { name: 'Comprobante de reembolso' })).toBeNull()
  })

  it('says when there is nothing yet', async () => {
    vi.mocked(getMyPayments).mockResolvedValue([])
    show()

    expect(await screen.findByText('Todavía no tienes movimientos.')).toBeTruthy()
  })

  it('offers to try again when the movements cannot be loaded', async () => {
    vi.mocked(getMyPayments).mockRejectedValueOnce(new BookingError(0))
    show()

    expect(await screen.findByText('No pudimos cargar tus movimientos. Intenta de nuevo.')).toBeTruthy()
    await userEvent.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(await screen.findByText('Consulta')).toBeTruthy()
  })

  it('opens a receipt and downloads it', async () => {
    show()
    await open()
    await userEvent.click(await screen.findByRole('button', { name: 'Descargar PDF' }))

    expect(downloadReceipt).toHaveBeenCalledWith('p1', 'CHARGE', 'PAY-000001')
  })

  it('offers the refund voucher once the money was returned', async () => {
    vi.mocked(getMyPayments).mockResolvedValue([{ ...paid, status: 'REFUNDED' }])
    show()
    await userEvent.click(await screen.findByRole('button', { name: 'Comprobante de reembolso' }))

    expect(await screen.findByText('Comprobante de reembolso PAY-000001')).toBeTruthy()
    expect(getReceipt).toHaveBeenCalledWith('p1', 'REFUND')
  })

  it('waits for a receipt that is being generated', async () => {
    vi.mocked(getReceipt).mockResolvedValueOnce(null)
    show()
    await open()

    expect(await screen.findByText('Tu recibo se está generando.')).toBeTruthy()
    await userEvent.click(screen.getByRole('button', { name: 'Actualizar' }))
    expect(await screen.findByRole('button', { name: 'Descargar PDF' })).toBeTruthy()
  })

  it.each([
    [404, 'No tienes acceso a este recibo.'],
    [0, 'No pudimos descargar el recibo. Intenta de nuevo.'],
  ])('explains a receipt that answers %i', async (status, message) => {
    vi.mocked(getReceipt).mockRejectedValue(new BookingError(status))
    show()
    await open()

    expect(await screen.findByText(message)).toBeTruthy()
  })

  it('says so when the download fails', async () => {
    vi.mocked(downloadReceipt).mockRejectedValue(new BookingError(0))
    show()
    await open()
    await userEvent.click(await screen.findByRole('button', { name: 'Descargar PDF' }))

    expect(await screen.findByText('No pudimos descargar el recibo. Intenta de nuevo.')).toBeTruthy()
  })
})

describe('VerifyPage', () => {
  const visit = () => render(
    <MemoryRouter initialEntries={['/verify/abc']}>
      <Routes><Route path="/verify/:code" element={<VerifyPage />} /></Routes>
    </MemoryRouter>)
  const found = { receiptNumber: 'PAY-000001', type: 'CHARGE' as const, issuedAt: '2030-01-01T15:00:00Z' }

  it.each([
    ['VALID' as const, 'Comprobante válido'],
    ['REFUNDED' as const, 'Comprobante reembolsado'],
  ])('shows a %s receipt', async (status, message) => {
    vi.mocked(verifyReceipt).mockResolvedValue({ ...found, status })
    visit()

    expect(await screen.findByText(message)).toBeTruthy()
    expect(verifyReceipt).toHaveBeenCalledWith('abc')
  })

  it('says when the code belongs to no receipt', async () => {
    vi.mocked(verifyReceipt).mockRejectedValue(new BookingError(404))
    visit()

    expect(await screen.findByText('No encontramos este comprobante.')).toBeTruthy()
  })
})
