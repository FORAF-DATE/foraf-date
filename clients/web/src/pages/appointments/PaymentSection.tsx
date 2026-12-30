import { Elements } from '@stripe/react-stripe-js'
import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import NoChangeWarning from '../../components/ui/NoChangeWarning'
import Notice from '../../components/ui/Notice'
import { stripe } from '../../config/stripe'
import { useCountdown } from '../../hooks/useCountdown'
import { usePayment } from '../../hooks/usePayment'
import { useWhenPaid } from '../../hooks/useWhenPaid'
import { formatCountdown, formatDay, formatTime } from '../../utils/clinicTime'
import { PAYMENT_MESSAGES } from '../../utils/paymentMessages'
import type { Hold } from '../../types/booking'
import CardForm from './CardForm'

interface PaymentSectionProps {
  hold: Hold
  serviceName: string
  specialistName: string
  onSessionLost: () => void
  /** The patient gave the payment up, or is done with it. */
  onLeave: () => void
  /** The payment was given up; without it, the same as leaving. */
  onCancelled?: () => void
  /** The appointment is confirmed. */
  onPaid: () => void
  onTryAgain: () => void
}

/** Pays a held slot: amount and card, and the check of the result. */
export default function PaymentSection({ hold, serviceName, specialistName, onSessionLost, onLeave, onCancelled, onPaid, onTryAgain }: PaymentSectionProps) {
  const payment = usePayment(hold, onSessionLost)
  const seconds = useCountdown(payment.hold)
  const card = stripe()
  const { step, intent } = payment
  useWhenPaid(step === 'paid', onPaid)
  const over = step === 'over' || (seconds === 0 && (step === 'form' || step === 'stopped'))

  return (
    <section className="profile-overview">
      <h2>Paga tu cita</h2>
      <p>{serviceName} con {specialistName}</p>
      <p>{formatDay(hold.startAt)}, {formatTime(hold.startAt)}</p>
      {!over && <NoChangeWarning hold={hold} />}
      {over && (
        <>
          <FormError message={PAYMENT_MESSAGES.over} />
          <Button className="profile-action" onClick={onTryAgain}>Volver a intentar</Button>
        </>
      )}
      {!over && step === 'starting' && <p>Cargando el pago…</p>}
      {!over && step === 'form' && intent && (
        <>
          <p role="status">Tienes {formatCountdown(seconds)} para pagar. Si el tiempo se acaba, perderás este horario.</p>
          <p><strong>Total: {intent.payment.amount} {intent.payment.currency}</strong></p>
          <FormError message={payment.message} />
          {card
            ? (
              <Elements key={intent.clientSecret} stripe={card} options={{ locale: 'es' }}>
                <CardForm clientSecret={intent.clientSecret} label="Pagar" onSending={payment.sending} onAnswer={payment.answered} />
              </Elements>
            )
            : <FormError message={PAYMENT_MESSAGES.unavailable} />}
        </>
      )}
      {!over && step === 'stopped' && (
        <>
          <FormError message={payment.message} />
          {payment.message !== PAYMENT_MESSAGES.alreadyPaid && payment.message !== PAYMENT_MESSAGES.denied && (
            <Button className="profile-action" onClick={payment.retry}>Reintentar</Button>
          )}
        </>
      )}
      {step === 'verifying' && <Notice>{payment.message}</Notice>}
      <div className="button-row">
        {step === 'form' && !over && (
          <Button className="secondary-button" onClick={() => void payment.cancel().then(onCancelled ?? onLeave)}>Cancelar pago</Button>
        )}
        {(step === 'verifying' || step === 'stopped') && !over && (
          <Button className="secondary-button" onClick={onLeave}>Volver</Button>
        )}
      </div>
    </section>
  )
}
