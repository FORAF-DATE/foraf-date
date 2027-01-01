import '@testing-library/jest-dom/vitest'
import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { expect, it, vi } from 'vitest'
import ClinicHoursForm from '../src/pages/rules/ClinicHoursForm'

const save = vi.fn()
vi.mock('../src/services/scheduleService', () => ({ saveClinicHours: (hours: unknown) => save(hours) }))

it('saves new hours and refuses a closing time before the opening one', async () => {
  save.mockResolvedValue({})
  render(<MemoryRouter><ClinicHoursForm hours={{ opening: '08:00', closing: '15:00' }} /></MemoryRouter>)
  const closing = screen.getByLabelText('Hora de cierre')
  const button = screen.getByRole('button', { name: 'Guardar horario de atención' })

  fireEvent.change(closing, { target: { value: '07:00' } })
  await userEvent.click(button)
  expect(screen.getByText('La hora de apertura debe ser anterior a la de cierre.')).toBeInTheDocument()
  expect(save).not.toHaveBeenCalled()

  fireEvent.change(closing, { target: { value: '18:00' } })
  await userEvent.click(button)
  expect(await screen.findByText('Horario de atención actualizado.')).toBeInTheDocument()
  expect(save).toHaveBeenCalledWith({ opening: '08:00', closing: '18:00' })
})
