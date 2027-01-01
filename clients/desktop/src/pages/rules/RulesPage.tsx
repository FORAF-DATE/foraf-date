import { useState } from 'react'
import FlaggedTable from '../../components/ui/FlaggedTable'
import { Loading, SuccessNotice } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import PageHeader from '../../components/ui/PageHeader'
import { useLiveBoard } from '../../hooks/useLiveBoard'
import { useRemoteData } from '../../hooks/useRemoteData'
import { cancelAppointment, getRules, listFlagged } from '../../services/appointmentService'
import { getClinicHours } from '../../services/scheduleService'
import type { FlaggedAppointment } from '../../types/appointment'
import ReasonDialog from '../reception/ReasonDialog'
import RescheduleDialog from '../reception/RescheduleDialog'
import ClinicHoursForm from './ClinicHoursForm'
import RulesForm from './RulesForm'

type Open = { kind: 'reschedule' | 'cancel'; appointment: FlaggedAppointment } | null

/** Administration sets the clinic's policy and solves the appointments a schedule change left behind. */
export default function RulesPage() {
  const [open, setOpen] = useState<Open>(null)
  const [done, setDone] = useState<string | null>(null)
  const live = useLiveBoard()
  const rules = useRemoteData(getRules, '', live.version)
  const hours = useRemoteData(getClinicHours, '', live.version)
  const flagged = useRemoteData(listFlagged, '', live.version)

  function finished(message: string) {
    setOpen(null)
    setDone(message)
    flagged.reload()
  }

  const close = () => setOpen(null)

  return (
    <section className="content-card">
      <PageHeader title="Reglas de citas" subtitle="Los cambios se aplican a lo que ocurra desde ahora." />
      {rules.state.status === 'loading' && <Loading />}
      {rules.state.status === 'error' && <LoadError message={rules.state.message} onRetry={rules.reload} />}
      {rules.state.status === 'ready' && <RulesForm rules={rules.state.data} />}

      <h2 className="rules-flagged-title">Horario de atención</h2>
      {hours.state.status === 'loading' && <Loading />}
      {hours.state.status === 'error' && <LoadError message={hours.state.message} onRetry={hours.reload} />}
      {hours.state.status === 'ready' && <ClinicHoursForm hours={hours.state.data} />}

      <h2 className="rules-flagged-title">Citas que requieren reprogramación</h2>
      <SuccessNotice message={done} />
      {flagged.state.status === 'loading' && <Loading />}
      {flagged.state.status === 'error' && <LoadError message={flagged.state.message} onRetry={flagged.reload} />}
      {flagged.state.status === 'ready' && (flagged.state.data.length === 0
        ? <p className="field-hint">No hay citas pendientes de reprogramar.</p>
        : <FlaggedTable appointments={flagged.state.data}
            onReschedule={(appointment) => { setDone(null); setOpen({ kind: 'reschedule', appointment }) }}
            onCancel={(appointment) => { setDone(null); setOpen({ kind: 'cancel', appointment }) }} />)}

      {open?.kind === 'reschedule' && (
        <RescheduleDialog appointment={open.appointment} requireReason liveVersion={live.version} onClose={close}
          onMoved={() => finished('Cita reprogramada.')} />
      )}
      {open?.kind === 'cancel' && (
        <ReasonDialog title="Cancelar cita" save={(reason) => cancelAppointment(open.appointment.id, reason)}
          onClose={close} onSaved={() => finished('Cita cancelada.')} />
      )}
    </section>
  )
}
