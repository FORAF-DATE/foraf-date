import { useState } from 'react'
import { signOut } from '../services/staffApi'
import { clearStaffSession, getStaffSession } from '../services/session'

interface SignOutButtonProps {
  onError: (message: string | null) => void
  onSignedOut: () => void
}

const SIGN_OUT_ERROR_MESSAGE = 'No pudimos cerrar la sesión. Inténtalo de nuevo.'

export default function SignOutButton({ onError, onSignedOut }: SignOutButtonProps) {
  const [isSigningOut, setIsSigningOut] = useState(false)

  async function handleClick() {
    const session = getStaffSession()
    setIsSigningOut(true)
    onError(null)

    try {
      if (session?.token) {
        await signOut(session.token)
      }
      clearStaffSession()
      onSignedOut()
    } catch {
      onError(SIGN_OUT_ERROR_MESSAGE)
      setIsSigningOut(false)
    }
  }

  return (
    <button type="button" className="btn-signout" onClick={handleClick} disabled={isSigningOut}>
      {isSigningOut ? 'Cerrando sesión...' : 'Cerrar sesión'}
    </button>
  )
}
