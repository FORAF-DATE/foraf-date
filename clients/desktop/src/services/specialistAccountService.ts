import type { StaffAccount } from '../types/staffAccount'
import { changeSpecialistStatus, listSpecialists } from './specialistService'

/**
 * A specialist whose account is disabled stops being booked, and their appointments ask to be rescheduled.
 * Answers what to tell whoever disabled it.
 */
export async function withdrawSpecialist(account: StaffAccount): Promise<string> {
  const closed = 'Cuenta desactivada. Su sesión se cerró.'
  if (account.role !== 'OPHTHALMOLOGIST' || !account.userId) return closed
  try {
    const profile = (await listSpecialists()).find((specialist) => specialist.authUserId === account.userId)
    if (!profile) return closed
    await changeSpecialistStatus(profile.id, 'INACTIVE')
    return `${closed} Ya no recibe reservas y sus citas piden reprogramarse.`
  } catch {
    return `${closed} No pudimos quitarle las reservas: desactívalo en «Especialistas».`
  }
}
