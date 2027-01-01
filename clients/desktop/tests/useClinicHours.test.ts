import { renderHook, waitFor } from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import { useClinicHours } from '../src/hooks/useClinicHours'

const read = vi.fn()
vi.mock('../src/services/scheduleService', () => ({ getClinicHours: () => read() }))

it('reads the hours again when a change is reported', async () => {
  read.mockResolvedValueOnce({ opening: '08:00', closing: '15:00' }).mockResolvedValueOnce({ opening: '09:00', closing: '18:00' })
  const { result, rerender } = renderHook((version: number) => useClinicHours(version), { initialProps: 0 })
  await waitFor(() => expect(read).toHaveBeenCalledTimes(1))

  rerender(1)

  await waitFor(() => expect(result.current).toEqual({ opening: '09:00', closing: '18:00' }))
})
