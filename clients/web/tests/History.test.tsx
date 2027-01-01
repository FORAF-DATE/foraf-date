import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import HistoryPage from '../src/pages/history/HistoryPage'
import { getMyRecord, getMyRecords, watchRecords } from '../src/services/recordService'
import { BookingError } from '../src/utils/bookingError'
import type { PatientRecord } from '../src/types/record'

vi.mock('../src/services/recordService')

const record: PatientRecord = {
  id: 'r1', appointmentId: 'a1', appointmentStart: '2030-01-02T15:00:00Z', serviceName: 'Control',
  specialistName: 'Dra. Vera', signedAt: '2030-01-02T15:30:00Z', reason: 'Ardor', diagnosis: 'Ojo seco',
  instructions: 'Descanso visual', addenda: [{ id: 'n1', note: 'Volver en un mes', createdAt: '2030-01-03T15:00:00Z' }],
  prescription: [{ medication: 'Lágrimas', dose: '1 gota', frequency: '8 h', duration: '' }],
}

let notify = () => {}
const show = () => render(<MemoryRouter><HistoryPage /></MemoryRouter>)
const press = (name: string) => userEvent.click(screen.getByRole('button', { name }))

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(getMyRecords).mockResolvedValue([record])
  vi.mocked(getMyRecord).mockResolvedValue(record)
  vi.mocked(watchRecords).mockImplementation((onChange) => {
    notify = onChange
    return () => undefined
  })
})

describe('Mi historial', () => {
  it('opens a consultation with its diagnosis, medicines, instructions and notes', async () => {
    show()
    await screen.findByText('Ojo seco')
    await press('Ver detalle')

    expect(await screen.findByText('Lágrimas · 1 gota · 8 h')).toBeTruthy()
    expect(screen.getByText('Descanso visual')).toBeTruthy()
    expect(screen.getByText(/Volver en un mes/)).toBeTruthy()
  })

  it('shows a newly signed consultation without reloading', async () => {
    vi.mocked(getMyRecords).mockResolvedValueOnce([])
    show()
    expect(await screen.findByText('Aún no tiene consultas registradas.')).toBeTruthy()

    act(() => notify())

    expect(await screen.findByText('Ojo seco')).toBeTruthy()
  })

  it('offers to try again when the history cannot be loaded', async () => {
    vi.mocked(getMyRecords).mockRejectedValueOnce(new BookingError(0))
    show()
    expect(await screen.findByText('No se pudo cargar su historial.')).toBeTruthy()

    await press('Reintentar')

    expect(await screen.findByText('Ojo seco')).toBeTruthy()
  })

  it('says when the consultation is not found', async () => {
    vi.mocked(getMyRecord).mockRejectedValue(new BookingError(404))
    show()
    await screen.findByText('Ojo seco')
    await press('Ver detalle')

    expect(await screen.findByText('No encontramos esa consulta.')).toBeTruthy()
  })
})
