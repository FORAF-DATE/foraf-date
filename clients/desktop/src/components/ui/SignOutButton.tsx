import Button from './Button'

export default function SignOutButton({ isSigningOut, onClick }: { isSigningOut: boolean; onClick: () => void }) {
  return (
    <Button className="btn-signout" onClick={onClick} disabled={isSigningOut}>
      {isSigningOut ? 'Cerrando sesión...' : 'Cerrar sesión'}
    </Button>
  )
}
