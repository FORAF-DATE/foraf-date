import '@testing-library/jest-dom/vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { isAllowedApiRequest } from '../electron/apiRoutes'
import PatientOrders from '../src/pages/ophthalmologist/PatientOrders'
import PendingOrdersPage from '../src/pages/ophthalmologist/PendingOrdersPage'

const id = '11111111-1111-1111-1111-111111111111'
const order = {
  id, appointmentId: id, patientId: id, patientName: 'Ana Torres', specialistId: id, specialistName: 'Dra. Vera',
  type: 'EXAM', examCode: 'MACULA_OCT', description: 'Ambos ojos', status: 'UPLOADED', returnReason: null,
  cancelReason: null, version: 2, createdAt: '2026-12-01T15:00:00Z',
  files: [{ id, fileName: 'oct.pdf', contentType: 'application/pdf', sizeBytes: 100 }],
}
let orders: unknown[] = []
let failure = 0
let calls: { call: string; body?: Record<string, unknown>; key?: string }[] = []

const answer = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response

beforeEach(() => {
  calls = []
  failure = 0
  orders = [order]
  vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
    const method = init?.method ?? 'GET'
    calls.push({
      call: `${method} ${url}`, body: init?.body ? JSON.parse(String(init.body)) : undefined,
      key: (init?.headers as Record<string, string>)?.['Idempotency-Key'],
    })
    if (method !== 'GET' && failure) return answer(failure, { detail: 'The order changed' })
    return answer(200, method === 'GET' ? orders : order)
  }))
})

afterEach(() => vi.unstubAllGlobals())

const press = (name: string) => userEvent.click(screen.getByRole('button', { name }))
const sent = (method: string) => calls.filter(({ call }) => call.startsWith(method))

describe('Órdenes por revisar', () => {
  const show = () => render(<MemoryRouter><PendingOrdersPage /></MemoryRouter>)

  it('marks as reviewed the result that was read', async () => {
    show()
    await screen.findByText('Ana Torres')
    await press('Marcar como revisada')

    expect(sent('PATCH')[0]).toMatchObject({ call: `PATCH /api/v1/orders/${id}/review`, body: { version: 2 } })
  })

  it('returns a result only with a reason', async () => {
    show()
    await screen.findByText('Ana Torres')
    await press('Devolver')
    await userEvent.click(screen.getAllByRole('button', { name: 'Devolver' })[1])
    expect(screen.getByRole('alert')).toHaveTextContent('Escriba el motivo.')

    await userEvent.type(screen.getByLabelText('Motivo (el paciente lo verá)'), 'Borroso')
    await userEvent.click(screen.getAllByRole('button', { name: 'Devolver' })[1])
    expect(sent('PATCH')[0].body).toEqual({ reason: 'Borroso', version: 2 })
  })

  it('says when the order changed on another screen', async () => {
    failure = 409
    show()
    await screen.findByText('Ana Torres')
    await press('Marcar como revisada')

    expect(await screen.findByRole('alert')).toHaveTextContent('La orden cambió en otra pantalla.')
  })

  it('says when there is nothing to review', async () => {
    orders = []
    show()
    expect(await screen.findByText('No hay resultados por revisar.')).toBeInTheDocument()
  })
})

describe('Órdenes del paciente', () => {
  it('issues an exam with a key that a repeated attempt keeps', async () => {
    orders = []
    failure = 503
    render(<MemoryRouter><PatientOrders patientId={id} appointmentId={id} /></MemoryRouter>)
    await screen.findByText('Este paciente no tiene órdenes.')
    await press('Emitir orden')
    expect(screen.getByRole('alert')).toHaveTextContent('Elija el examen')

    await userEvent.selectOptions(screen.getByLabelText('Examen'), 'MACULA_OCT')
    await userEvent.type(screen.getByLabelText('Indicaciones de la orden'), 'Ambos ojos')
    await press('Emitir orden')
    failure = 0
    await press('Emitir orden')

    const posts = sent('POST')
    expect(posts[1].body).toEqual({ appointmentId: id, type: 'EXAM', examCode: 'MACULA_OCT', description: 'Ambos ojos' })
    expect(posts[1].key).toBe(posts[0].key)
    expect(await screen.findByText('Orden emitida.')).toBeInTheDocument()
  })

  it('offers no new order outside a consultation', async () => {
    render(<MemoryRouter><PatientOrders patientId={id} appointmentId={null} /></MemoryRouter>)
    await screen.findByText('Ana Torres')
    expect(screen.queryByRole('button', { name: 'Emitir orden' })).not.toBeInTheDocument()
  })

  it('lets the desktop call only what the screens use', () => {
    const allowed = (method: string, path: string) => isAllowedApiRequest({ service: 'orders', method, path })
    expect(allowed('GET', 'orders/pending-review')).toBe(true)
    expect(allowed('PATCH', `orders/${id}/review`)).toBe(true)
    expect(allowed('POST', `orders/${id}/files`)).toBe(false)
    expect(allowed('DELETE', `orders/${id}`)).toBe(false)
  })
})
