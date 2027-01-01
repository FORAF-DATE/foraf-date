import { useNavigate } from 'react-router-dom'
import { PATHS } from '../../config/paths'
import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import { useOrderNotices } from '../../hooks/useAvailabilityNotices'
import { useLoaded } from '../../hooks/useLoaded'
import { getMyOrders } from '../../services/orderService'
import OrderItem from './OrderItem'

const LOAD_ERROR = 'No se pudieron cargar sus órdenes.'

/** "Mis órdenes": the exams and referrals the ophthalmologists asked the patient for. */
export default function OrdersPage() {
  const navigate = useNavigate()
  const onSessionLost = () => {
    navigate(PATHS.signIn, { replace: true, state: { message: 'Inicia sesión para continuar.' } })
  }
  const orders = useLoaded('orders', getMyOrders, onSessionLost)
  useOrderNotices(orders.reload)

  function content() {
    if (orders.error && !orders.data) {
      return (
        <>
          <FormError message={LOAD_ERROR} />
          <Button className="profile-action" onClick={orders.reload}>Reintentar</Button>
        </>
      )
    }
    if (!orders.data) return <p>Cargando sus órdenes…</p>
    if (orders.data.length === 0) return <p>Aún no tiene órdenes de exámenes.</p>
    return (
      <ul className="booking-options">
        {orders.data.map((order) => (
          <OrderItem key={order.id} order={order} onChanged={orders.reload} onSessionLost={onSessionLost} />
        ))}
      </ul>
    )
  }

  return (
    <>
      <header className="patient-section-header">
        <h1>Mis órdenes</h1>
        <p className="subtitle">Descargue la orden, hágase el examen y suba aquí el resultado.</p>
      </header>
      <div className="booking">{content()}</div>
    </>
  )
}
