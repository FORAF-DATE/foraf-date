import { useState } from 'react'
import { signOut } from '../services/authApi'
import { clearToken, getToken } from '../services/session'

interface SignOutButtonProps {
  onError: (message: string | null) => void
  onSignedOut: () => void
}

const SIGN_OUT_ERROR_MESSAGE = 'No pudimos cerrar la sesión. Inténtalo de nuevo.'

export default function SignOutButton({ onError, onSignedOut }: SignOutButtonProps) {
  const [isSigningOut, setIsSigningOut] = useState(false)

  async function handleClick() {
    const token = getToken()
    setIsSigningOut(true)
    onError(null)

    try {
      if (token) {
        await signOut(token)
      }
      clearToken()
      onSignedOut()
    } catch {
      onError(SIGN_OUT_ERROR_MESSAGE)
      setIsSigningOut(false)
    }
  }

  return (
    <button type="button" className="btn-outline" onClick={handleClick} disabled={isSigningOut}>
      {isSigningOut ? 'Cerrando sesión...' : 'Cerrar sesión'}
    </button>
  )
}
