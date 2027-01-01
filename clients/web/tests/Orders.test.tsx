import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import OrdersPage from '../src/pages/orders/OrdersPage'
import VerifyOrderPage from '../src/pages/orders/VerifyOrderPage'
import {
  checkOrder, getMyOrders, removeResult, saveOrderPdf, uploadResult, watchOrders,
} from '../src/services/orderService'
import type { PatientOrder } from '../src/types/order'
import { BookingError } from '../src/utils/bookingError'

vi.mock('../src/services/orderService')

const order: PatientOrder = {
  id: 'o1', type: 'EXAM', examCode: 'MACULA_OCT', description: 'Ambos ojos', status: 'RETURNED',
  specialistName: 'Dra. Vera', returnReason: 'Borroso', cancelReason: null, createdAt: '2030-01-02T15:00:00Z',
  files: [{ id: 'f1', fileName: 'oct.pdf', contentType: 'application/pdf', sizeBytes: 10 }],
}
const pdf = new File(['%PDF'], 'nuevo.pdf', { type: 'application/pdf' })
const label = 'Subir resultado (PDF, JPG o PNG, máximo 10 MB)'

let notify = () => {}
const show = () => render(<MemoryRouter><OrdersPage /></MemoryRouter>)
const press = (name: string) => userEvent.click(screen.getByRole('button', { name }))

beforeEach(() => {
  vi.clearAllMocks()
  vi.mocked(getMyOrders).mockResolvedValue([order])
  vi.mocked(uploadResult).mockResolvedValue()
  vi.mocked(removeResult).mockResolvedValue()
  vi.mocked(saveOrderPdf).mockResolvedValue()
  vi.mocked(watchOrders).mockImplementation((onChange) => {
    notify = onChange
    return () => undefined
  })
})

describe('Mis órdenes', () => {
  it('shows why a result was returned, and sends, removes and downloads', async () => {
    show()
    expect(await screen.findByText('Motivo de la devolución: Borroso')).toBeTruthy()

    await userEvent.upload(screen.getByLabelText(label), pdf)
    expect(await screen.findByText('Resultado enviado.')).toBeTruthy()
    expect(uploadResult).toHaveBeenCalledWith('o1', pdf)
    await press('Quitar oct.pdf')
    await waitFor(() => expect(removeResult).toHaveBeenCalledWith('o1', 'f1'))
    await press('Descargar orden (PDF)')
    await waitFor(() => expect(saveOrderPdf).toHaveBeenCalledWith('o1'))
  })

  it('does not send a file of another type', async () => {
    show()
    await screen.findByLabelText(label)

    await userEvent.setup({ applyAccept: false })
      .upload(screen.getByLabelText(label), new File(['x'], 'a.txt', { type: 'text/plain' }))

    expect(screen.getByRole('alert').textContent).toContain('Solo se aceptan archivos PDF, JPG o PNG.')
    expect(uploadResult).not.toHaveBeenCalled()
  })

  it('says when the server refuses the file', async () => {
    vi.mocked(uploadResult).mockRejectedValueOnce(new BookingError(409))
    show()
    await userEvent.upload(await screen.findByLabelText(label), pdf)

    expect((await screen.findByRole('alert')).textContent).toContain('El archivo no es válido o la orden cambió.')
  })

  it('takes no more files once reviewed, and updates on its own', async () => {
    show()
    await screen.findByLabelText(label)
    vi.mocked(getMyOrders).mockResolvedValue([{ ...order, status: 'REVIEWED' }])

    act(() => notify())

    expect(await screen.findByText('Revisada por el oftalmólogo')).toBeTruthy()
    expect(screen.queryByLabelText(label)).toBeNull()
    expect(screen.queryByRole('button', { name: 'Quitar oct.pdf' })).toBeNull()
  })
})

describe('Verificación de orden', () => {
  const open = () => render(
    <MemoryRouter initialEntries={['/verify-order/abc']}>
      <Routes><Route path="/verify-order/:code" element={<VerifyOrderPage />} /></Routes>
    </MemoryRouter>,
  )

  it('shows only what identifies a valid order', async () => {
    vi.mocked(checkOrder).mockResolvedValue({
      type: 'EXAM', issuedAt: '2030-01-02T15:00:00Z', ophthalmologist: 'Dra. Vera', patientInitials: 'A.T.',
      cancelled: false,
    })
    open()

    expect(await screen.findByText('Orden válida')).toBeTruthy()
    expect(screen.getByText('Paciente: A.T.')).toBeTruthy()
  })

  it('says when the code is not of any order', async () => {
    vi.mocked(checkOrder).mockRejectedValue(new BookingError(404))
    open()

    expect(await screen.findByText('No encontramos esta orden.')).toBeTruthy()
  })
})
