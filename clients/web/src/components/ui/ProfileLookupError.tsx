import Button from './Button'
import FormError from './FormError'

interface ProfileLookupErrorProps {
  message: string
  onRetry: () => void
}

export default function ProfileLookupError({ message, onRetry }: ProfileLookupErrorProps) {
  return (
    <section className="profile-overview profile-overview--error" aria-labelledby="profile-lookup-title">
      <h2 id="profile-lookup-title">No pudimos consultar tus datos</h2>
      <FormError message={message} />
      <Button className="profile-action" onClick={onRetry}>
        Reintentar
      </Button>
    </section>
  )
}
