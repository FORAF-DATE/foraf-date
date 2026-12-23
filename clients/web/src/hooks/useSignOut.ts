import { useState } from 'react'
import { signOut } from '../services/authService'

const SIGN_OUT_ERROR_MESSAGE = 'No pudimos cerrar la sesión. Inténtalo de nuevo.'

/** Ends the session and keeps the error to show when the request fails. */
export function useSignOut(onSignedOut: () => void) {
  const [isSigningOut, setIsSigningOut] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function submit() {
    setIsSigningOut(true)
    setError(null)

    try {
      await signOut()
      onSignedOut()
    } catch {
      setError(SIGN_OUT_ERROR_MESSAGE)
      setIsSigningOut(false)
    }
  }

  return { isSigningOut, error, signOut: submit, clearError: () => setError(null) }
}
