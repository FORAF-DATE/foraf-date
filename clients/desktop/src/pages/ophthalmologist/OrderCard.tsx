import { useState } from 'react'
import { useApiError } from '../../hooks/useApiError'
import { cancelOrder, openResultFile, returnOrder, reviewOrder } from '../../services/orderService'
import type { Order } from '../../types/order'
import { dateTimeInClinic } from '../../utils/clinicTime'
import { orderName, orderSaveMessage, orderStatusLabel } from '../../utils/orderLabels'
import Button from '../../components/ui/Button'
import Dialog from '../../components/ui/Dialog'
import { FormError } from '../../components/ui/Feedback'

type Asking = 'return' | 'cancel' | null

/** An order with its result files and what the ophthalmologist can do with it in its state. */
export default function OrderCard({ order, onChanged }: { order: Order; onChanged: () => void }) {
  const describeError = useApiError()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [asking, setAsking] = useState<Asking>(null)
  const [reason, setReason] = useState('')
  const title = `${orderName(order)} del ${dateTimeInClinic(order.createdAt)}`

  async function run(action: () => Promise<unknown>, changes = true) {
    setBusy(true)
    setError(null)
    try {
      await action()
      setAsking(null)
      setReason('')
      if (changes) onChanged()
    } catch (failure) {
      describeError(failure)
      setError(orderSaveMessage(failure))
    } finally {
      setBusy(false)
    }
  }

  const confirmReason = () => {
    if (!reason.trim()) {
      setError('Escriba el motivo.')
      return
    }
    void run(() => (asking === 'return'
      ? returnOrder(order.id, reason.trim(), order.version) : cancelOrder(order.id, reason.trim())))
  }

  const ask = (what: Asking) => {
    setError(null)
    setReason('')
    setAsking(what)
  }

  return (
    <article className="profile-section" aria-label={title}>
      <h3>{title}</h3>
      <dl className="profile-summary">
        <div><dt>Paciente</dt><dd>{order.patientName}</dd></div>
        <div><dt>Emitida por</dt><dd>{order.specialistName}</dd></div>
        <div><dt>Estado</dt><dd>{orderStatusLabel(order.status)}</dd></div>
        <div><dt>Indicaciones</dt><dd>{order.description}</dd></div>
        {order.status === 'RETURNED' && <div><dt>Motivo de devolución</dt><dd>{order.returnReason}</dd></div>}
        {order.status === 'CANCELLED' && <div><dt>Motivo de anulación</dt><dd>{order.cancelReason}</dd></div>}
      </dl>
      {order.files.length > 0 && (
        <ul>
          {order.files.map((file) => (
            <li key={file.id}>
              {file.fileName}{' '}
              <Button className="btn btn-small" aria-label={`Abrir ${file.fileName}`} disabled={busy}
                onClick={() => void run(() => openResultFile(order.id, file.id), false)}>
                Abrir
              </Button>
            </li>
          ))}
        </ul>
      )}
      {!asking && <FormError message={error} />}
      <div className="form-actions">
        {order.status === 'UPLOADED' && (
          <>
            <Button className="btn btn-primary" disabled={busy}
              onClick={() => void run(() => reviewOrder(order.id, order.version))}>
              Marcar como revisada
            </Button>
            <Button className="btn btn-secondary" disabled={busy} onClick={() => ask('return')}>Devolver</Button>
          </>
        )}
        {order.status === 'ISSUED' && (
          <Button className="btn btn-secondary" disabled={busy} onClick={() => ask('cancel')}>Anular orden</Button>
        )}
      </div>
      {asking && (
        <Dialog title={asking === 'return' ? 'Devolver resultado' : 'Anular orden'} busy={busy} onClose={() => ask(null)}>
          <div className="field">
            <label htmlFor={`reason-${order.id}`}>Motivo (el paciente lo verá)</label>
            <textarea id={`reason-${order.id}`} rows={3} maxLength={500} value={reason}
              onChange={(event) => setReason(event.target.value)} />
          </div>
          <FormError message={error} />
          <div className="dialog-actions">
            <Button className="btn btn-secondary" onClick={() => ask(null)} disabled={busy}>Cancelar</Button>
            <Button className="btn btn-primary" onClick={confirmReason} disabled={busy}>
              {asking === 'return' ? 'Devolver' : 'Anular'}
            </Button>
          </div>
        </Dialog>
      )}
    </article>
  )
}
