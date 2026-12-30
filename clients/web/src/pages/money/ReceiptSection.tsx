import { useState } from 'react'
import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import Notice from '../../components/ui/Notice'
import { useLoaded } from '../../hooks/useLoaded'
import { downloadReceipt, getReceipt } from '../../services/paymentService'
import type { Receipt, ReceiptType } from '../../types/payment'
import { BookingError } from '../../utils/bookingError'
import { formatDay, formatTime } from '../../utils/clinicTime'

const DENIED = 'No tienes acceso a este recibo.'
const FAILED = 'No pudimos descargar el recibo. Intenta de nuevo.'

/** Another patient's receipt is answered as missing, so both mean the same to whoever asks. */
const messageOf = (failure: unknown) =>
  failure instanceof BookingError && (failure.status === 403 || failure.status === 404) ? DENIED : FAILED

interface ReceiptSectionProps {
  paymentId: string
  type: ReceiptType
  onBack: () => void
  onSessionLost: () => void
}

export default function ReceiptSection({ paymentId, type, onBack, onSessionLost }: ReceiptSectionProps) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const found = useLoaded(`${paymentId}-${type}`, async () => {
    try {
      return { receipt: await getReceipt(paymentId, type), failure: '' }
    } catch (failure) {
      if (failure instanceof BookingError && failure.status === 401) throw failure
      return { receipt: null, failure: messageOf(failure) }
    }
  }, onSessionLost)

  async function download(receipt: Receipt) {
    setBusy(true)
    setError('')
    try {
      await downloadReceipt(paymentId, type, receipt.receiptNumber)
    } catch (failure) {
      if (failure instanceof BookingError && failure.status === 401) onSessionLost()
      else setError(messageOf(failure))
    } finally {
      setBusy(false)
    }
  }

  function content() {
    if (!found.data) return <p>Cargando…</p>
    const { receipt, failure } = found.data
    if (failure) {
      return (
        <>
          <FormError message={failure} />
          {failure === FAILED && <Button onClick={found.reload}>Reintentar</Button>}
        </>
      )
    }
    if (!receipt) {
      return (
        <>
          <Notice>Tu recibo se está generando.</Notice>
          <Button onClick={found.reload}>Actualizar</Button>
        </>
      )
    }
    return (
      <>
        <h2>{type === 'CHARGE' ? 'Comprobante de pago' : 'Comprobante de reembolso'} {receipt.receiptNumber}</h2>
        <p>{receipt.appointment.service} con {receipt.appointment.specialist}</p>
        <p>{formatDay(receipt.appointment.startAt)}, {formatTime(receipt.appointment.startAt)}</p>
        <p>Monto: {receipt.payment.amount} {receipt.payment.currency}</p>
        <p>Emitido: {formatDay(receipt.issuedAt)}, {formatTime(receipt.issuedAt)}</p>
        <p>Comprobante de prueba: no se movió dinero real.</p>
        <FormError message={error} />
        <Button disabled={busy} onClick={() => download(receipt)}>{busy ? 'Descargando…' : 'Descargar PDF'}</Button>
      </>
    )
  }

  return (
    <section className="profile-overview">
      {content()}
      <Button className="secondary-button" onClick={onBack}>Volver</Button>
    </section>
  )
}
