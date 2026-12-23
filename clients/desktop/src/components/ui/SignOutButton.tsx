import { useState } from 'react'
import { signOut } from '../../services/staffApi'

interface SignOutButtonProps {
  onError: (message: string | null) => void
  onSignedOut: () => void
}

const SIGN_OUT_ERROR_MESSAGE = 'No pudimos cerrar la sesión. Inténtalo de nuevo.'

export default function SignOutButton({ onError, onSignedOut }: SignOutButtonProps) {
  const [isSigningOut, setIsSigningOut] = useState(false)

  async function handleClick() {
    setIsSigningOut(true)
    onError(null)

    try {
      await signOut()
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
