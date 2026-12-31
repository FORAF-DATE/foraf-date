import '@testing-library/jest-dom/vitest'
import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { isAllowedApiRequest } from '../electron/apiRoutes'
import AuthorizationsPage from '../src/pages/cash/AuthorizationsPage'
import CashDeskPage from '../src/pages/cash/CashDeskPage'
import BookingDialog from '../src/pages/reception/BookingDialog'
import { ApiConnectionError, ApiProblemError } from '../src/utils/errors'
import { paymentMessage } from '../src/utils/paymentErrors'

const fetchMock = vi.fn()
let answers: Record<string, () => Response> = {}
let calls: string[] = []

const answer = (status: number, body: unknown) => () =>
  ({ ok: status < 300, status, json: async () => body }) as Response
const totals = { collected: '15.00', refunded: '0.00', balance: '15.00' }
const id = '11111111-1111-1111-1111-111111111111'

beforeEach(() => {
  calls = []
  answers = {}
  fetchMock.mockImplementation(async (url: string, init?: RequestInit) => {
    const call = `${init?.method ?? 'GET'} ${url}`
    calls.push(call)
    const found = Object.keys(answers).find((part) => call.includes(part))
    if (!found) throw new Error(`Unexpected request: ${call}`)
    return answers[found]()
  })
  vi.stubGlobal('fetch', fetchMock)
})

afterEach(() => vi.unstubAllGlobals())

/** The live stream of the board, whose notices a test sends by hand. */
let notify = () => {}
vi.mock('../src/services/liveUpdates', () => ({
  followAgenda: (_target: unknown, onChange: () => void) => {
    notify = onChange
    return () => undefined
  },
}))

const show = (page: React.ReactNode) => render(<MemoryRouter>{page}</MemoryRouter>)
const press = (name: string) => userEvent.click(screen.getByRole('button', { name }))

describe('Caja', () => {
  beforeEach(() => {
    answers['movements/daily-closing'] = answer(200, { date: '2030-01-01', cash: totals, online: totals, total: totals })
    answers['movements?date'] = answer(200, [{ paymentId: id, patientName: 'Ana Paz', type: 'CHARGE', method: 'COUNTER',
      amount: '15.00', currency: 'USD', createdAt: '2030-01-01T15:00:00Z' }])
    answers['refunds/lookup'] = answer(200, { patientName: 'Ana Paz',
      refunds: [{ paymentId: id, amount: '15.00', currency: 'USD', authorized: true }] })
    answers['refunds/delivery'] = answer(200, {})
  })

  const search = async (value: string) => {
    await userEvent.type(screen.getByLabelText('Cédula del paciente'), value)
    await press('Buscar reembolsos')
  }

  it('shows the movements and totals of the day', async () => {
    show(<CashDeskPage />)

    expect(await screen.findByText('En la clínica')).toBeInTheDocument()
    expect(screen.getByText('Efectivo')).toBeInTheDocument()
  })

  it('reads the refunds and movements again when something changes elsewhere', async () => {
    show(<CashDeskPage />)
    await search('1710034065')
    await screen.findByRole('button', { name: 'Confirmar entrega' })
    answers['refunds/lookup'] = answer(200, { patientName: null, refunds: [] })
    calls = []

    act(() => notify())

    expect(await screen.findByText('No hay reembolsos pendientes para este paciente.')).toBeInTheDocument()
    expect(calls.some((call) => call.includes('movements?date'))).toBe(true)
  })

  it('asks for a valid identification number before searching', async () => {
    show(<CashDeskPage />)
    await search('123')

    expect(screen.getByText('Ingresa un número de cédula válido.')).toBeInTheDocument()
    expect(calls.some((call) => call.includes('lookup'))).toBe(false)
  })

  it('hands out an authorized refund', async () => {
    show(<CashDeskPage />)
    await search('1710034065')
    await userEvent.click(await screen.findByRole('button', { name: 'Confirmar entrega' }))

    expect(await screen.findByText('Reembolso entregado.')).toBeInTheDocument()
    expect(calls).toContain(`POST /api/v1/payments/${id}/refunds/delivery`)
  })

  it('does not let a refund that was not authorized be delivered', async () => {
    answers['refunds/lookup'] = answer(200, { patientName: 'Ana Paz',
      refunds: [{ paymentId: id, amount: '15.00', currency: 'USD', authorized: false }] })
    show(<CashDeskPage />)
    await search('1710034065')

    expect(await screen.findByRole('button', { name: 'Confirmar entrega' })).toBeDisabled()
    expect(screen.getByText('Pendiente de autorización del administrador.')).toBeInTheDocument()
  })

  it('says when the patient has nothing to collect', async () => {
    answers['refunds/lookup'] = answer(200, { patientName: null, refunds: [] })
    show(<CashDeskPage />)
    await search('1710034065')

    expect(await screen.findByText('No hay reembolsos pendientes para este paciente.')).toBeInTheDocument()
  })
})

describe('Reembolsos por autorizar', () => {
  beforeEach(() => {
    answers['pending-authorization'] = answer(200, [{ paymentId: id, patientName: 'Ana Paz', amount: '15.00',
      currency: 'USD', method: 'ONLINE', appointmentAt: '2030-01-01T15:00:00Z', deadline: '2030-01-03T15:00:00Z' }])
    answers['refunds/authorization'] = answer(200, {})
  })

  it('shows the new list when something changes elsewhere', async () => {
    show(<AuthorizationsPage />)
    await screen.findByRole('button', { name: 'Autorizar reembolso' })
    answers['pending-authorization'] = answer(200, [])

    act(() => notify())

    expect(await screen.findByText('No hay reembolsos por autorizar.')).toBeInTheDocument()
  })

  it('shows the dates as day, month and year in clinic time', async () => {
    show(<AuthorizationsPage />)

    expect(await screen.findByText('Cita: 01/01/2030 10:00 · Se puede autorizar hasta 03/01/2030 10:00')).toBeInTheDocument()
  })

  it('requires the reason and then authorizes', async () => {
    show(<AuthorizationsPage />)
    await userEvent.click(await screen.findByRole('button', { name: 'Autorizar reembolso' }))
    expect(screen.getByText('Escribe la razón del reembolso.')).toBeInTheDocument()

    await userEvent.type(screen.getByLabelText('Razón del reembolso'), 'Emergencia médica')
    await press('Autorizar reembolso')

    expect(await screen.findByText('Reembolso autorizado.')).toBeInTheDocument()
  })
})

describe('Cobro en recepción', () => {
  const onBooked = vi.fn()
  const onClose = vi.fn()

  beforeEach(() => {
    vi.clearAllMocks()
    answers['patients?term'] = answer(200, [{ patientId: id, fullName: 'Ana Paz', identificationNumber: '1710034065' }])
    answers['specialists?serviceId'] = answer(200, [{ id, fullName: 'Dra. Vera' }])
    answers['availability?'] = answer(200, [{ start: '2030-01-02T15:00:00Z', end: '2030-01-02T15:30:00Z' }])
    answers['catalog/price'] = answer(200, { price: 15 })
    answers['GET /api/v1/services'] = answer(200, [{ id, name: 'Consulta', active: true }])
    answers['specialties'] = answer(200, [])
    answers['POST /api/v1/appointments/holds'] = answer(201, { id, paymentRequired: true })
    answers['POST /api/v1/payments/counter'] = answer(201, {})
    answers[`DELETE /api/v1/appointments/holds/${id}`] = answer(200, {})
    answers[`${id}/confirm`] = answer(200, {})
  })

  async function book() {
    show(<BookingDialog liveVersion={0} onBooked={onBooked} onClose={onClose} />)
    await userEvent.type(screen.getByLabelText('Paciente (nombre o cédula)'), 'Ana')
    await press('Buscar paciente')
    await userEvent.selectOptions(await screen.findByLabelText('Resultado'), id)
    await userEvent.selectOptions(screen.getByLabelText('Servicio'), await screen.findByRole('option', { name: 'Consulta' }))
    await userEvent.selectOptions(screen.getByLabelText(/Especialista/), await screen.findByRole('option', { name: 'Dra. Vera' }))
    await userEvent.click(await screen.findByRole('button', { name: '10:00' }))
    await press('Registrar cita')
  }

  it('charges in cash and only says it was registered', async () => {
    await book()
    expect(await screen.findByText('Total: 15.00 USD')).toBeInTheDocument()

    await press('Confirmar cobro')

    await waitFor(() => expect(onBooked).toHaveBeenCalledWith('Pago registrado. La cita está confirmada.'))
    expect(calls).toContain('POST /api/v1/payments/counter')
  })

  it('frees the slot when it is closed without charging', async () => {
    await book()
    await screen.findByText('Total: 15.00 USD')

    await press('Cancelar')

    expect(onClose).toHaveBeenCalled()
    expect(calls).toContain(`DELETE /api/v1/appointments/holds/${id}`)
  })

  it('books at once when nothing has to be paid', async () => {
    answers['POST /api/v1/appointments/holds'] = answer(201, { id, paymentRequired: false })
    await book()

    await waitFor(() => expect(onBooked).toHaveBeenCalledWith('Cita registrada.'))
  })

  it('offers to set the price when there is none', async () => {
    answers['POST /api/v1/appointments/holds'] = answer(201, { id, paymentRequired: false })
    answers['catalog/price'] = answer(200, { price: 0 })
    await book()

    expect(await screen.findByRole('link', { name: 'Configura el precio' })).toBeInTheDocument()
  })
})

describe('payment messages and routes', () => {
  it.each([
    [new ApiConnectionError(), 'search', 'No pudimos buscar los reembolsos. Intenta de nuevo.'],
    [new ApiProblemError(403), 'charge', 'No tienes permiso para registrar pagos.'],
    [new ApiProblemError(409), 'charge', 'Esta cita ya está pagada.'],
    [new ApiConnectionError(), 'charge', 'No se pudo registrar el pago. Verifica antes de reintentar.'],
    [new ApiProblemError(409, 'x', 'ALREADY_DELIVERED'), 'deliver', 'Este reembolso ya fue entregado.'],
    [new ApiProblemError(403), 'deliver', 'No tienes acceso a la caja.'],
    [new ApiProblemError(409, 'x', 'WINDOW_CLOSED'), 'authorize', 'El plazo de 3 días terminó.'],
    [new ApiProblemError(409, 'x', 'ALREADY_AUTHORIZED'), 'authorize', 'Este reembolso ya fue autorizado.'],
    [new ApiProblemError(409, 'x', 'NOT_ELIGIBLE'), 'authorize', 'Esta cita no admite un reembolso excepcional.'],
    [new ApiProblemError(503), 'authorize', 'No se pudo autorizar. Intenta de nuevo.'],
  ] as const)('%s on %s', (error, action, message) => {
    expect(paymentMessage(error, action)).toBe(message)
  })

  it('lets the renderer reach only the desk calls of MS-Payments', () => {
    const allowed = (method: string, path: string) => isAllowedApiRequest({ service: 'payments', method, path })

    expect(allowed('POST', 'counter')).toBe(true)
    expect(allowed('GET', 'refunds/lookup?identification=1710034065')).toBe(true)
    expect(allowed('GET', 'movements/daily-closing?date=2030-01-01')).toBe(true)
    expect(allowed('POST', `${id}/refunds/authorization`)).toBe(true)
    expect(allowed('POST', 'intents')).toBe(false)
    expect(allowed('GET', 'me')).toBe(false)
  })
})
