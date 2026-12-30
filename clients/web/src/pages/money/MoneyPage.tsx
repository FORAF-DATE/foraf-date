import { useNavigate } from 'react-router-dom'
import { PATHS } from '../../config/paths'
import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import { useAvailabilityNotices } from '../../hooks/useAvailabilityNotices'
import { useKept } from '../../hooks/useKept'
import { useLoaded } from '../../hooks/useLoaded'
import { getMyAppointments } from '../../services/bookingService'
import { getMyPayments } from '../../services/paymentService'
import type { ReceiptType } from '../../types/payment'
import { formatDay, formatTime } from '../../utils/clinicTime'
import { hasMoved, moneyStatus } from '../../utils/moneyStatus'
import ReceiptSection from './ReceiptSection'

const LOAD_ERROR = 'No pudimos cargar tus movimientos. Intenta de nuevo.'

interface Selected {
  paymentId: string
  type: ReceiptType
}

/** "Mis movimientos": the patient's payments and refunds, with their receipts. */
export default function MoneyPage() {
  const navigate = useNavigate()
  const onSessionLost = () => {
    navigate(PATHS.signIn, { replace: true, state: { message: 'Inicia sesión para continuar.' } })
  }
  const [selected, setSelected] = useKept<Selected | null>('receipt', null)
  const money = useLoaded('money', async () => {
    const [payments, appointments] = await Promise.all([getMyPayments(), getMyAppointments()])
    return payments.filter(hasMoved).map((payment) => ({
      payment, appointment: appointments.find((appointment) => appointment.id === payment.appointmentId),
    }))
  }, onSessionLost)
  // A refund changes the appointment's payment, which arrives with the same notices.
  useAvailabilityNotices(money.reload)

  function content() {
    if (selected) {
      return (
        <ReceiptSection paymentId={selected.paymentId} type={selected.type} onBack={() => setSelected(null)}
          onSessionLost={onSessionLost} />
      )
    }
    if (money.error && !money.data) {
      return (
        <>
          <FormError message={LOAD_ERROR} />
          <Button className="profile-action" onClick={money.reload}>Reintentar</Button>
        </>
      )
    }
    if (!money.data) return <p>Cargando tus movimientos…</p>
    if (money.data.length === 0) return <p>Todavía no tienes movimientos.</p>
    return (
      <ul className="booking-options">
        {money.data.map(({ payment, appointment }) => {
          const { label, hint } = moneyStatus(payment)
          const at = appointment?.startAt ?? payment.createdAt
          return (
            <li key={payment.paymentId} className="profile-overview">
              <strong>{appointment?.serviceName ?? 'Cita'}</strong>
              <span>{formatDay(at)}, {formatTime(at)}</span>
              <span>{payment.amount} {payment.currency}</span>
              <span>{label}</span>
              {hint && <p className="reschedule-warning">{hint}</p>}
              <Button onClick={() => setSelected({ paymentId: payment.paymentId, type: 'CHARGE' })}>
                Comprobante
              </Button>
              {payment.status === 'REFUNDED' && (
                <Button className="secondary-button"
                  onClick={() => setSelected({ paymentId: payment.paymentId, type: 'REFUND' })}>
                  Comprobante de reembolso
                </Button>
              )}
            </li>
          )
        })}
      </ul>
    )
  }

  return (
    <>
      <header className="patient-section-header">
        <h1>Mis movimientos</h1>
        <p className="subtitle">Tus pagos, reembolsos y comprobantes.</p>
      </header>
      <div className="booking">{content()}</div>
    </>
  )
}
