import { beforeEach, describe, expect, it, vi } from 'vitest'
import { restoreSpecialist, withdrawSpecialist } from '../src/services/specialistAccountService'
import { changeSpecialistStatus, listSpecialists } from '../src/services/specialistService'
import type { Specialist } from '../src/types/specialist'

vi.mock('../src/services/specialistService')

const account = { username: 'doc', displayName: 'Dra. Vera', role: 'OPHTHALMOLOGIST', enabled: false, userId: 'u1' }

describe('withdrawSpecialist', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    vi.mocked(listSpecialists).mockResolvedValue([{ id: 's1', authUserId: 'u1' } as Specialist])
  })

  it('stops the bookings of a disabled specialist', async () => {
    expect(await withdrawSpecialist(account)).toContain('Dra. Vera ya no recibe reservas')
    expect(changeSpecialistStatus).toHaveBeenCalledWith('s1', 'INACTIVE')
  })

  it('does nothing for reception', async () => {
    await withdrawSpecialist({ ...account, role: 'RECEPTIONIST' })

    expect(changeSpecialistStatus).not.toHaveBeenCalled()
  })

  it('says what to do when it could not be done', async () => {
    vi.mocked(changeSpecialistStatus).mockRejectedValue(new Error('down'))

    expect(await withdrawSpecialist(account)).toContain('desactívalo en «Especialistas»')
  })
})

describe('restoreSpecialist', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    vi.mocked(listSpecialists).mockResolvedValue([{ id: 's1', authUserId: 'u1' } as Specialist])
  })

  it('offers an enabled specialist again', async () => {
    expect(await restoreSpecialist({ ...account, enabled: true })).toContain('Dra. Vera vuelve a aparecer')
    expect(changeSpecialistStatus).toHaveBeenCalledWith('s1', 'ACTIVE')
  })

  it('says what to do when it could not be done', async () => {
    vi.mocked(changeSpecialistStatus).mockRejectedValue(new Error('down'))

    expect(await restoreSpecialist(account)).toContain('actívalo en «Especialistas»')
  })
})
