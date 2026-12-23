import Button from './Button'

interface LoadErrorProps {
  message: string
  /** Without it only the message is shown. */
  onRetry?: () => void
}

/** The error of a failed request, with the button that tries again. */
export default function LoadError({ message, onRetry }: LoadErrorProps) {
  return (
    <div className="form-error" role="alert">
      <div>{message}</div>
      {onRetry && (
        <div className="error-retry-action">
          <Button className="btn-retry-inline" onClick={onRetry}>Reintentar</Button>
        </div>
      )}
    </div>
  )
}
