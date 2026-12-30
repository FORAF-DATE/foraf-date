import { useState, type FormEvent } from 'react'
import Button from '../../components/ui/Button'
import { FormError, SuccessNotice } from '../../components/ui/Feedback'
import PageHeader from '../../components/ui/PageHeader'
import TextField from '../../components/ui/TextField'
import { BOARD_STREAM } from '../../../shared/bridge'
import { useAgendaVersion } from '../../hooks/useAgendaVersion'
import { useKept } from '../../hooks/useKept'
import { useLiveRefresh } from '../../hooks/useLiveRefresh'
import { usePaymentAction } from '../../hooks/usePaymentAction'
import { confirmDelivery, findRefunds } from '../../services/paymentService'
import type { DeskRefunds } from '../../types/payment'
import { todayInClinic } from '../../utils/clinicTime'
import DailyMovements from './DailyMovements'

/** "Caja": hands out cash refunds and shows the money of each day. */
export default function CashDeskPage() {
  const [identification, setIdentification] = useState('')
  const [found, setFound] = useState<DeskRefunds | null>(null)
  const [date, setDate] = useKept('cashDate', todayInClinic)
  const [delivered, setDelivered] = useState(0)
  const [searched, setSearched] = useState('')
  // Every change of a payment reaches its appointment, which the board stream announces.
  const liveVersion = useAgendaVersion(BOARD_STREAM, true)
  useLiveRefresh(liveVersion, async () => {
    if (searched) setFound(await findRefunds(searched))
  })
  const action = usePaymentAction()

  async function lookUp(event: FormEvent) {
    event.preventDefault()
    setFound(null)
    setSearched('')
    if (!/^\d{10}$/.test(identification)) {
      action.setError('Ingresa un número de cédula válido.')
      return
    }
    await action.run('search', async () => {
      setFound(await findRefunds(identification))
      setSearched(identification)
    }, '')
  }

  async function deliver(paymentId: string) {
    const done = await action.run('deliver', () => confirmDelivery(paymentId), 'Reembolso entregado.')
    if (!done) return
    setFound((current) => current && { ...current, refunds: current.refunds.filter((item) => item.paymentId !== paymentId) })
    setDelivered((count) => count + 1)
  }

  return (
    <section className="content-card">
      <PageHeader title="Caja" subtitle="Entrega de reembolsos en efectivo y movimientos del día." />

      <form className="reception-toolbar" onSubmit={(event) => void lookUp(event)}>
        <TextField id="refund-identification" label="Cédula del paciente" inputMode="numeric" value={identification}
          onChange={(event) => setIdentification(event.target.value.trim())} />
        <Button type="submit" className="btn btn-primary" disabled={action.busy}>Buscar reembolsos</Button>
      </form>
      <SuccessNotice message={action.notice || null} />
      <FormError message={action.error} />

      {found && found.refunds.length === 0 && (
        <p className="field-hint">No hay reembolsos pendientes para este paciente.</p>
      )}
      {found && found.refunds.length > 0 && (
        <>
          <h2>{found.patientName}</h2>
          <p className="field-hint">Revisa su documento de identidad antes de entregar el dinero.</p>
          <ul>
            {found.refunds.map((refund) => (
              <li key={refund.paymentId}>
                <strong>{refund.amount} {refund.currency}</strong>{' '}
                <Button className="btn btn-primary" disabled={action.busy || !refund.authorized}
                  onClick={() => void deliver(refund.paymentId)}>
                  Confirmar entrega
                </Button>
                {!refund.authorized && <span className="field-hint"> Pendiente de autorización del administrador.</span>}
              </li>
            ))}
          </ul>
        </>
      )}

      <div className="reception-toolbar">
        <TextField id="cash-date" label="Fecha" type="date" value={date}
          onChange={(event) => setDate(event.target.value || todayInClinic())} />
      </div>
      <DailyMovements date={date} version={liveVersion + delivered} />
    </section>
  )
}
