import { useCallback, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { PATHS } from '../config/paths'
import { restoreSpecialist, withdrawSpecialist } from '../services/specialistAccountService'
import { setStaffAccountEnabled } from '../services/staffAccountsService'
import type { StaffAccount } from '../types/staffAccount'
import { describeStaffAccountError } from '../utils/staffAccountErrors'
import { useConfirmation } from './useConfirmation'

interface StaffAccessForChange {
  currentPassword: () => string | null
  replaceAccount: (account: StaffAccount) => void
  /** Asks for the password again, showing why. */
  lock: (message: string) => void
}

/** Enables or disables a staff account after confirming. */
export function useStaffStatusChange({ currentPassword, replaceAccount, lock }: StaffAccessForChange) {
  const navigate = useNavigate()
  const confirmation = useConfirmation<StaffAccount>()
  const [notice, setNotice] = useState<string | null>(null)
  const clearNotice = useCallback(() => setNotice(null), [])

  function ask(account: StaffAccount) {
    setNotice(null)
    confirmation.open(account)
  }

  function confirm() {
    return confirmation.run(async (target) => {
      const password = currentPassword()
      if (password === null) return
      const enable = !target.enabled
      const changed = await setStaffAccountEnabled(target.username, enable, password)
      replaceAccount(changed)
      setNotice(await (enable ? restoreSpecialist(changed) : withdrawSpecialist(changed)))
    }, (error) => {
      const described = describeStaffAccountError(error)
      if (described.sessionExpired) navigate(PATHS.signIn, { replace: true })
      else if (described.wrongPassword) {
        confirmation.close()
        lock(described.message)
      } else return described.message
      return null
    })
  }

  return { notice, clearNotice, confirmation, ask, confirm }
}
