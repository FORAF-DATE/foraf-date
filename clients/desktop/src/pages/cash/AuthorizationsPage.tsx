import { useState } from 'react'
import Button from '../../components/ui/Button'
import { FormError, Loading, SuccessNotice } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import PageHeader from '../../components/ui/PageHeader'
import TextField from '../../components/ui/TextField'
import { BOARD_STREAM } from '../../../shared/bridge'
import { useAgendaVersion } from '../../hooks/useAgendaVersion'
import { usePaymentAction } from '../../hooks/usePaymentAction'
import { useRemoteData } from '../../hooks/useRemoteData'
import { authorizeRefund, listPendingAuthorizations } from '../../services/paymentService'
import { dayInClinic, formatTime } from '../../utils/clinicTime'

const when = (instant: string) => `${dayInClinic(instant)} ${formatTime(instant)}`

/** "Reembolsos por autorizar": missed appointments that can still be paid back. */
export default function AuthorizationsPage() {
  const pending = useRemoteData(listPendingAuthorizations, '', useAgendaVersion(BOARD_STREAM, true))
  const [reasons, setReasons] = useState<Record<string, string>>({})
  const action = usePaymentAction()

  async function authorize(paymentId: string) {
    const reason = (reasons[paymentId] ?? '').trim()
    if (!reason) {
      action.setError('Escribe la razón del reembolso.')
      return
    }
    if (await action.run('authorize', () => authorizeRefund(paymentId, reason), 'Reembolso autorizado.')) pending.reload()
  }

  function content() {
    if (pending.state.status === 'loading') return <Loading />
    if (pending.state.status === 'error') return <LoadError message={pending.state.message} onRetry={pending.reload} />
    if (pending.state.data.length === 0) return <p className="field-hint">No hay reembolsos por autorizar.</p>
    return (
      <ul>
        {pending.state.data.map((item) => (
          <li key={item.paymentId}>
            <p><strong>{item.patientName ?? 'Sin nombre'}</strong> · {item.amount} {item.currency}</p>
            <p className="field-hint">Cita: {when(item.appointmentAt)} · Se puede autorizar hasta {when(item.deadline)}</p>
            <TextField id={`reason-${item.paymentId}`} label="Razón del reembolso" maxLength={500}
              value={reasons[item.paymentId] ?? ''}
              onChange={(event) => setReasons((all) => ({ ...all, [item.paymentId]: event.target.value }))} />
            <Button className="btn btn-primary" disabled={action.busy} onClick={() => void authorize(item.paymentId)}>
              Autorizar reembolso
            </Button>
          </li>
        ))}
      </ul>
    )
  }

  return (
    <section className="content-card">
      <PageHeader title="Reembolsos por autorizar" subtitle="Citas a las que el paciente no asistió, dentro del plazo de 3 días." />
      <SuccessNotice message={action.notice || null} />
      <FormError message={action.error} />
      {content()}
    </section>
  )
}
