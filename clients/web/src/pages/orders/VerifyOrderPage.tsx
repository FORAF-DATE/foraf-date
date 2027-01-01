import { useParams } from 'react-router-dom'
import AuthCard from '../../components/layout/AuthCard'
import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import Notice from '../../components/ui/Notice'
import { useLoaded } from '../../hooks/useLoaded'
import { checkOrder } from '../../services/orderService'
import { BookingError } from '../../utils/bookingError'
import { formatDay } from '../../utils/clinicTime'

/** What the QR of an order opens: a laboratory can check it without signing in. */
export default function VerifyOrderPage() {
  const { code = '' } = useParams()
  const found = useLoaded(code, async () => {
    try {
      return { order: await checkOrder(code) }
    } catch (failure) {
      if (failure instanceof BookingError && failure.status === 404) return { order: null }
      throw failure
    }
  }, () => undefined)

  function content() {
    if (found.error) {
      return (
        <>
          <FormError message="No pudimos verificar la orden. Intenta de nuevo." />
          <Button onClick={found.reload}>Reintentar</Button>
        </>
      )
    }
    if (!found.data) return <p>Verificando…</p>
    const { order } = found.data
    if (!order) return <FormError message="No encontramos esta orden." />
    return (
      <>
        {order.cancelled ? <FormError message="Orden anulada" /> : <Notice>Orden válida</Notice>}
        <p>Tipo: {order.type === 'REFERRAL' ? 'Derivación externa' : 'Examen'}</p>
        <p>Emitida: {formatDay(order.issuedAt)}</p>
        <p>Oftalmólogo: {order.ophthalmologist}</p>
        <p>Paciente: {order.patientInitials}</p>
      </>
    )
  }

  return (
    <AuthCard>
      <h1>Verificación de orden</h1>
      {content()}
    </AuthCard>
  )
}
