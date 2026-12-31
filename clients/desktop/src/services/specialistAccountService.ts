import type { SpecialistStatus } from '../types/specialist'
import type { StaffAccount } from '../types/staffAccount'
import { changeSpecialistStatus, listSpecialists } from './specialistService'

/**
 * The profile of a specialist follows their account: disabled, they stop being booked; enabled, they are offered again.
 * Both answer what to tell whoever changed the account.
 */
export function withdrawSpecialist(account: StaffAccount): Promise<string> {
  const closed = 'Cuenta desactivada. Su sesión se cerró.'
  return setProfile(account, 'INACTIVE', closed,
    `${closed} Ya no recibe reservas; sus citas se reprograman o, si nadie más las atiende, se cancelan.`,
    `${closed} No pudimos quitarle las reservas: desactívalo en «Especialistas».`)
}

export function restoreSpecialist(account: StaffAccount): Promise<string> {
  const open = 'Cuenta activada correctamente.'
  return setProfile(account, 'ACTIVE', open, `${open} Vuelve a aparecer al agendar.`,
    `${open} No pudimos devolverlo a las reservas: actívalo en «Especialistas».`)
}

async function setProfile(account: StaffAccount, status: SpecialistStatus, unaffected: string, done: string,
  failed: string): Promise<string> {
  if (account.role !== 'OPHTHALMOLOGIST' || !account.userId) return unaffected
  try {
    const profile = (await listSpecialists()).find((specialist) => specialist.authUserId === account.userId)
    if (!profile) return unaffected
    await changeSpecialistStatus(profile.id, status)
    return done
  } catch {
    return failed
  }
}
