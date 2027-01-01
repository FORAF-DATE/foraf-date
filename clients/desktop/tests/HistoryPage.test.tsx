import '@testing-library/jest-dom/vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { isAllowedApiRequest } from '../electron/apiRoutes'
import HistoryPage from '../src/pages/ophthalmologist/HistoryPage'

const id = '11111111-1111-1111-1111-111111111111'
const appointment = {
  appointmentId: id, patientId: id, specialistId: 'me', serviceName: 'Control', specialistName: 'Dra. Vera',
  startAt: '2026-12-01T15:00:00Z', status: 'IN_CONSULTATION',
}
let history: unknown[] = []
let forbidden = false
let calls: { call: string; body?: Record<string, unknown> }[] = []

const answer = (status: number, body: unknown) => ({ ok: status < 300, status, json: async () => body }) as Response

beforeEach(() => {
  calls = []
  forbidden = false
  history = [{ appointment, editable: true, record: null }]
  vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
    const call = `${init?.method ?? 'GET'} ${url}`
    const body = init?.body ? JSON.parse(String(init.body)) : undefined
    calls.push({ call, body })
    if (forbidden) return answer(403, { detail: 'You have no access' })
    if (call.includes('/orders/')) return answer(200, [])
    if (call.includes('/history')) return answer(200, history)
    if (call.includes('specialists/me')) return answer(200, { id: 'me' })
    if (call.includes('/sign')) return answer(200, {})
    if (call.startsWith('PUT')) return answer(200, { id, version: 0, signed: false, content: body, addenda: [] })
    return answer(200, history[0])
  }))
})

afterEach(() => vi.unstubAllGlobals())

const show = () => render(
  <MemoryRouter initialEntries={[`/historial/${id}`]}>
    <Routes><Route path="/historial/:appointmentId" element={<HistoryPage />} /></Routes>
  </MemoryRouter>,
)
const press = (name: string) => userEvent.click(screen.getByRole('button', { name }))
const type = (label: string, text: string) => userEvent.type(screen.getByLabelText(label), text)

describe('Historia clínica', () => {
  it('asks for the reason and the diagnosis before signing', async () => {
    show()
    await screen.findByRole('button', { name: 'Firmar consulta' })
    await press('Firmar consulta')

    expect(screen.getByRole('alert')).toHaveTextContent('Complete el motivo y el diagnóstico para firmar.')
  })

  it('does not save a medicine without dose and frequency', async () => {
    show()
    await screen.findByRole('button', { name: 'Agregar medicamento' })
    await press('Agregar medicamento')
    await type('Medicamento', 'Timolol')
    await press('Guardar borrador')

    expect(screen.getByRole('alert')).toHaveTextContent('Complete el medicamento, la dosis y la frecuencia.')
    expect(calls.some(({ call }) => call.startsWith('PUT'))).toBe(false)
  })

  it('saves the draft and then signs that version', async () => {
    show()
    await screen.findByRole('button', { name: 'Firmar consulta' })
    await type('Motivo de consulta', 'Visión borrosa')
    await type('Diagnóstico', 'Miopía')
    await press('Guardar borrador')
    expect(await screen.findByText('Borrador guardado.')).toBeInTheDocument()

    await press('Firmar consulta')
    await press('Firmar')

    expect(await screen.findByText('Consulta firmada.')).toBeInTheDocument()
    expect(calls.find(({ call }) => call.includes('/sign'))?.body).toEqual({ version: 0 })
  })

  it('tells there is no record and no access', async () => {
    history = [{ appointment: { ...appointment, status: 'COMPLETED' }, editable: false, record: null }]
    const first = show()
    expect(await screen.findByText('Esta cita no tiene consulta registrada.')).toBeInTheDocument()
    first.unmount()

    forbidden = true
    show()
    expect(await screen.findByText('No tiene acceso al historial de este paciente.')).toBeInTheDocument()
  })

  it('allows the main process to reach only the record routes', () => {
    const allows = (method: string, path: string) => isAllowedApiRequest({ service: 'records', method, path })

    expect(allows('GET', `patients/${id}/history`)).toBe(true)
    expect(allows('POST', `consultations/${id}/sign`)).toBe(true)
    expect(allows('DELETE', `consultations/${id}`)).toBe(false)
    expect(allows('GET', 'me')).toBe(false)
  })
})

describe('Historia clínica: detalle y lista', () => {
  it('opens on the appointment and goes back to the list of appointments', async () => {
    show()
    await screen.findByRole('button', { name: 'Firmar consulta' })
    expect(screen.queryByRole('table')).not.toBeInTheDocument()

    await press('Volver al historial')
    expect(screen.getByRole('table')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Firmar consulta' })).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Volver a mi agenda' })).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: /Ver detalle/ }))
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })
})
