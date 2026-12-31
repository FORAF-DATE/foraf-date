import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, expect, it, vi } from 'vitest'
import { useServiceNotices } from '../src/hooks/useAvailabilityNotices'
import { usePatientProfile } from '../src/hooks/usePatientProfile'
import BookingPage from '../src/pages/booking/BookingPage'
import { getAvailability, getServices, getSpecialists } from '../src/services/bookingService'

vi.mock('../src/services/bookingService')
vi.mock('../src/hooks/useAvailabilityNotices')
vi.mock('../src/hooks/usePatientProfile')

beforeEach(() => {
  vi.clearAllMocks()
  sessionStorage.clear()
})

it('goes back to the specialists when the chosen one is gone from the updated catalog', async () => {
  let catalogChanged = () => {}
  vi.mocked(useServiceNotices).mockImplementation((onChange) => { catalogChanged = onChange })
  vi.mocked(usePatientProfile).mockReturnValue({ status: 'ready' } as unknown as ReturnType<typeof usePatientProfile>)
  vi.mocked(getServices).mockResolvedValue([{ id: 's1', name: 'Retina', description: '' }])
  vi.mocked(getSpecialists).mockResolvedValue([{ id: 'd1', fullName: 'Dra. Vera' }])
  vi.mocked(getAvailability).mockResolvedValue([])
  const user = userEvent.setup()
  render(<MemoryRouter><BookingPage /></MemoryRouter>)
  await user.click(await screen.findByText('Retina'))
  await user.click(await screen.findByText('Dra. Vera'))
  await screen.findByText('3. Horario')

  vi.mocked(getSpecialists).mockResolvedValue([])
  await act(async () => catalogChanged())

  expect(await screen.findByText('El especialista que elegiste ya no está disponible.')).toBeTruthy()
  expect(screen.getByText('2. Especialista')).toBeTruthy()
})
