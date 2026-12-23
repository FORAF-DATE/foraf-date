import Button from './Button'

export default function SessionLoading({ error, onRetry }: { error?: string; onRetry: () => void }) {
  if (!error) return <p role="status">Cargando tu cuenta…</p>
  return (
    <>
      <p role="alert">{error}</p>
      <Button onClick={onRetry}>Reintentar</Button>
    </>
  )
}
