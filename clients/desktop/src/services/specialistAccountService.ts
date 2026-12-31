import type { SpecialistStatus } from '../types/specialist'
import type { StaffAccount } from '../types/staffAccount'
import { changeSpecialistStatus, listSpecialists } from './specialistService'

/**
 * The profile of a specialist follows their account: disabled, they stop being booked; enabled, they are offered again.
 * Both answer what to tell whoever changed the account.
 */
export function withdrawSpecialist(account: StaffAccount): Promise<string> {
  const name = account.displayName
  const closed = `Desactivaste la cuenta de ${name} y se cerró la sesión de esa cuenta.`
  return setProfile(account, 'INACTIVE', closed,
    `${closed} ${name} ya no recibe reservas: sus citas quedan por reprogramar y, si nadie más puede atenderlas, `
      + 'se cancelan.',
    `${closed} No pudimos quitarle las reservas: desactívalo en «Especialistas».`)
}

export function restoreSpecialist(account: StaffAccount): Promise<string> {
  const name = account.displayName
  const open = `Activaste la cuenta de ${name}.`
  return setProfile(account, 'ACTIVE', open, `${open} ${name} vuelve a aparecer al agendar.`,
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
