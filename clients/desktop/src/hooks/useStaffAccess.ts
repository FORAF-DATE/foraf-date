import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { PATHS } from '../config/paths'
import { listStaffAccounts } from '../services/staffAccountsService'
import type { StaffAccount } from '../types/staffAccount'
import { describeStaffAccountError } from '../utils/staffAccountErrors'

/** The staff accounts, locked behind the administrator's password. */
export function useStaffAccess() {
  const navigate = useNavigate()
  // The password lives only in this screen: it is sent with each request and gone when the screen closes.
  const passwordRef = useRef<string | null>(null)
  const [accounts, setAccounts] = useState<StaffAccount[] | null>(null)
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [unlocking, setUnlocking] = useState(false)

  useEffect(() => () => { passwordRef.current = null }, [])

  const lock = useCallback((message: string) => {
    passwordRef.current = null
    setAccounts(null)
    setPassword('')
    setError(message)
  }, [])

  async function unlock(event: FormEvent, onUnlocked: () => void) {
    event.preventDefault()
    if (password.trim() === '') {
      setError('Escribe tu contraseña.')
      return
    }
    setUnlocking(true)
    setError(null)
    try {
      const loaded = await listStaffAccounts(password)
      passwordRef.current = password
      setPassword('')
      onUnlocked()
      setAccounts(loaded)
    } catch (failure) {
      const described = describeStaffAccountError(failure)
      if (described.sessionExpired) navigate(PATHS.signIn, { replace: true })
      setError(described.message)
    } finally {
      setUnlocking(false)
    }
  }

  function replaceAccount(updated: StaffAccount) {
    setAccounts((current) => current && current.map((account) => (account.username === updated.username ? updated : account)))
  }

  return { accounts, password, setPassword, error, unlocking, unlock, lock, replaceAccount, currentPassword: () => passwordRef.current }
}
