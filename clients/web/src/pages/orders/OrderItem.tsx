import { useState } from 'react'
import Button from '../../components/ui/Button'
import FileField from '../../components/ui/FileField'
import FormError from '../../components/ui/FormError'
import Notice from '../../components/ui/Notice'
import { removeResult, saveOrderPdf, uploadResult } from '../../services/orderService'
import type { PatientOrder } from '../../types/order'
import { BookingError } from '../../utils/bookingError'
import { formatDay } from '../../utils/clinicTime'
import { FILE_TYPES, MAX_FILES, ORDER_STATUS, fileProblem, orderMessage, orderName } from '../../utils/orders'

interface OrderItemProps {
  order: PatientOrder
  onChanged: () => void
  onSessionLost: () => void
}

/** One order: its PDF, the results sent and, while it accepts them, sending and removing them. */
export default function OrderItem({ order, onChanged, onSessionLost }: OrderItemProps) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const accepts = order.status !== 'REVIEWED' && order.status !== 'CANCELLED'
  const inputId = `result-${order.id}`

  async function run(action: () => Promise<void>, done = '') {
    setBusy(true)
    setError('')
    setNotice('')
    try {
      await action()
      setNotice(done)
    } catch (failure) {
      if (failure instanceof BookingError && failure.status === 401) onSessionLost()
      else setError(orderMessage(failure))
    } finally {
      setBusy(false)
      onChanged()
    }
  }

  function choose(file: File) {
    const problem = fileProblem(file)
    if (problem) {
      setNotice('')
      setError(problem)
      return
    }
    void run(() => uploadResult(order.id, file), 'Resultado enviado.')
  }

  return (
    <li className="profile-overview">
      <strong>{orderName(order)}</strong>
      <span>{formatDay(order.createdAt)} · {order.specialistName}</span>
      <span>{ORDER_STATUS[order.status]}</span>
      <span>{order.description}</span>
      {order.status === 'RETURNED' && <span>Motivo de la devolución: {order.returnReason}</span>}
      {order.status === 'CANCELLED' && <span>Motivo de la anulación: {order.cancelReason}</span>}
      {order.files.map((file) => (
        <span key={file.id}>
          {file.fileName}
          {accepts && (
            <Button aria-label={`Quitar ${file.fileName}`} disabled={busy}
              onClick={() => void run(() => removeResult(order.id, file.id))}>Quitar</Button>
          )}
        </span>
      ))}
      {accepts && order.files.length < MAX_FILES && (
        <FileField id={inputId} label="Subir resultado (PDF, JPG o PNG, máximo 10 MB)" accept={FILE_TYPES.join(',')}
          disabled={busy} onFile={choose} />
      )}
      {busy && <span>Procesando…</span>}
      {notice && <Notice>{notice}</Notice>}
      <FormError message={error} />
      <Button disabled={busy} onClick={() => void run(() => saveOrderPdf(order.id))}>Descargar orden (PDF)</Button>
    </li>
  )
}
