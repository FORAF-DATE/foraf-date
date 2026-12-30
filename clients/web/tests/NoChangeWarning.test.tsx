import { render, screen } from '@testing-library/react'
import { expect, it } from 'vitest'
import NoChangeWarning from '../src/components/ui/NoChangeWarning'
import type { Hold } from '../src/types/booking'

const hold = { changeDeadlineHours: 24 } as Hold

it('warns before booking an appointment that can no longer be changed', () => {
  render(<NoChangeWarning hold={{ ...hold, deadlinePassed: true }} />)

  expect(screen.getByText(/menos de 24 horas/)).toBeTruthy()
})

it('says nothing while there is time to change it', () => {
  const { container } = render(<NoChangeWarning hold={{ ...hold, deadlinePassed: false }} />)

  expect(container.textContent).toBe('')
})
