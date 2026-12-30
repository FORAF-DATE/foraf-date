import { useParams } from 'react-router-dom'
import AuthCard from '../../components/layout/AuthCard'
import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import Notice from '../../components/ui/Notice'
import { useLoaded } from '../../hooks/useLoaded'
import { verifyReceipt } from '../../services/paymentService'
import { BookingError } from '../../utils/bookingError'
import { formatDay, formatTime } from '../../utils/clinicTime'

/** What the QR of a receipt opens: anyone holding it can check it, without signing in. */
export default function VerifyPage() {
  const { code = '' } = useParams()
  const found = useLoaded(code, async () => {
    try {
      return { receipt: await verifyReceipt(code) }
    } catch (failure) {
      if (failure instanceof BookingError && failure.status === 404) return { receipt: null }
      throw failure
    }
  }, () => undefined)

  function content() {
    if (found.error) {
      return (
        <>
          <FormError message="No pudimos verificar el comprobante. Intenta de nuevo." />
          <Button onClick={found.reload}>Reintentar</Button>
        </>
      )
    }
    if (!found.data) return <p>Verificando…</p>
    const { receipt } = found.data
    if (!receipt) return <FormError message="No encontramos este comprobante." />
    return (
      <>
        <Notice>{receipt.status === 'REFUNDED' ? 'Comprobante reembolsado' : 'Comprobante válido'}</Notice>
        <p>Número: {receipt.receiptNumber}</p>
        <p>Emitido: {formatDay(receipt.issuedAt)}, {formatTime(receipt.issuedAt)}</p>
        <p>Comprobante de prueba: no se movió dinero real.</p>
      </>
    )
  }

  return (
    <AuthCard>
      <h1>Verificación de comprobante</h1>
      {content()}
    </AuthCard>
  )
}
