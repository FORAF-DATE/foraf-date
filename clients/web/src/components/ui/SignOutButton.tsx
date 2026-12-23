import Button from './Button'

interface SignOutButtonProps {
  isSigningOut: boolean
  onClick: () => void
}

export default function SignOutButton({ isSigningOut, onClick }: SignOutButtonProps) {
  return (
    <Button className="btn-outline" onClick={onClick} disabled={isSigningOut}>
      {isSigningOut ? 'Cerrando sesión...' : 'Cerrar sesión'}
    </Button>
  )
}
