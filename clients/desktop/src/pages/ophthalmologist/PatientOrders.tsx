import { useRef, useState, type FormEvent } from 'react'
import Button from '../../components/ui/Button'
import { FormError, Loading, SuccessNotice } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import OrderCard from './OrderCard'
import SelectField from '../../components/ui/SelectField'
import { useApiError } from '../../hooks/useApiError'
import { useLiveOrders } from '../../hooks/useLiveOrders'
import { useRemoteData } from '../../hooks/useRemoteData'
import { issueOrder, readPatientOrders } from '../../services/orderService'
import type { OrderType } from '../../types/order'
import { EXAMS, orderSaveMessage } from '../../utils/orderLabels'

interface PatientOrdersProps {
  patientId: string
  /** The appointment in consultation, the only one an order can be issued from. */
  appointmentId: string | null
}

export default function PatientOrders({ patientId, appointmentId }: PatientOrdersProps) {
  const { version, refresh } = useLiveOrders()
  const orders = useRemoteData(() => readPatientOrders(patientId), patientId, version)

  function list() {
    if (orders.state.status === 'loading') return <Loading />
    if (orders.state.status === 'error') {
      return <LoadError message="No se pudieron cargar las órdenes." onRetry={orders.reload} />
    }
    if (orders.state.data.length === 0) return <p className="field-hint">Este paciente no tiene órdenes.</p>
    return orders.state.data.map((order) => <OrderCard key={order.id} order={order} onChanged={refresh} />)
  }

  return (
    <section className="profile-section">
      <h2>Órdenes de exámenes y derivaciones</h2>
      {appointmentId && <IssueForm key={appointmentId} appointmentId={appointmentId} onIssued={refresh} />}
      {list()}
    </section>
  )
}

function IssueForm({ appointmentId, onIssued }: { appointmentId: string; onIssued: () => void }) {
  const describeError = useApiError()
  const [type, setType] = useState<OrderType>('EXAM')
  const [examCode, setExamCode] = useState('')
  const [description, setDescription] = useState('')
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const key = useRef(crypto.randomUUID())

  async function submit(event: FormEvent) {
    event.preventDefault()
    setNotice(null)
    if ((type === 'EXAM' && !examCode) || !description.trim()) {
      setError('Elija el examen y escriba las indicaciones.')
      return
    }
    setBusy(true)
    setError(null)
    try {
      await issueOrder({ appointmentId, type, examCode: type === 'EXAM' ? examCode : null,
        description: description.trim() }, key.current)
      key.current = crypto.randomUUID()
      setExamCode('')
      setDescription('')
      setNotice('Orden emitida.')
      onIssued()
    } catch (failure) {
      describeError(failure)
      setError(orderSaveMessage(failure))
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={(event) => void submit(event)} noValidate>
      <SelectField id="order-type" label="Tipo de orden" placeholder="Seleccione…" value={type}
        options={[{ value: 'EXAM', label: 'Examen' }, { value: 'REFERRAL', label: 'Derivación externa' }]}
        onChange={(event) => setType(event.target.value as OrderType)} />
      {type === 'EXAM' && (
        <SelectField id="order-exam" label="Examen" placeholder="Seleccione…" value={examCode}
          options={EXAMS.map(([value, label]) => ({ value, label }))}
          onChange={(event) => setExamCode(event.target.value)} />
      )}
      <div className="field">
        <label htmlFor="order-description">Indicaciones de la orden</label>
        <textarea id="order-description" rows={3} maxLength={2000} value={description}
          onChange={(event) => setDescription(event.target.value)} />
      </div>
      <SuccessNotice message={notice} />
      <FormError message={error} />
      <div className="form-actions">
        <Button type="submit" className="btn btn-secondary" disabled={busy}>Emitir orden</Button>
      </div>
    </form>
  )
}
