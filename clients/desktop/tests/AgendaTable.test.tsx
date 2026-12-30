import { render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import AgendaTable, { EXCEPTIONS } from '../src/components/ui/AgendaTable'
import type { BoardAppointment } from '../src/types/appointment'

const appointment = { id: 'a1', patientName: 'Ana Paz', startAt: '2030-01-02T15:00:00Z',
  status: 'NOT_ATTENDED' } as BoardAppointment

describe('AgendaTable', () => {
  it.each([['reception', undefined], ['administration', EXCEPTIONS]])(
    'lets %s move or cancel an appointment that was not attended', (_who, actions) => {
      render(<AgendaTable appointments={[appointment]} actions={actions} busy={false} onAction={vi.fn()} />)

      expect(screen.getByRole('button', { name: 'Reprogramar: Ana Paz' })).toBeTruthy()
      expect(screen.getByRole('button', { name: 'Cancelar: Ana Paz' })).toBeTruthy()
    })

  it('lets reception record that someone who checked in left', () => {
    render(<AgendaTable appointments={[{ ...appointment, status: 'CHECKED_IN' }]} busy={false} onAction={vi.fn()} />)

    expect(screen.getByRole('button', { name: 'Se retiró: Ana Paz' })).toBeTruthy()
  })
})
