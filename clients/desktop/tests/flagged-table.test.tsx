import '@testing-library/jest-dom/vitest'
import { render, screen } from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import FlaggedTable from '../src/components/ui/FlaggedTable'
import type { FlaggedAppointment } from '../src/types/appointment'

it('shows when a flagged appointment is as day, month and year in clinic time', () => {
  const flagged = { id: 'a1', startAt: '2030-01-01T04:30:00Z' } as FlaggedAppointment

  render(<FlaggedTable appointments={[flagged]} onReschedule={vi.fn()} onCancel={vi.fn()} />)

  expect(screen.getByRole('cell', { name: '31/12/2029 23:30' })).toBeInTheDocument()
})
