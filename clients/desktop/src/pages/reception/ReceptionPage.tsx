import { useState } from 'react'
import { BOARD_STREAM } from '../../../shared/bridge'
import AgendaTable, { type AgendaAction } from '../../components/ui/AgendaTable'
import Button from '../../components/ui/Button'
import { FormError, Loading, SuccessNotice } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import PageHeader from '../../components/ui/PageHeader'
import TextField from '../../components/ui/TextField'
import { useAgendaVersion } from '../../hooks/useAgendaVersion'
import { useReceptionAction } from '../../hooks/useReceptionAction'
import { useRemoteData } from '../../hooks/useRemoteData'
import { checkInByCode, checkInById, correctNoShow, listDayBoard, markNotAttended } from '../../services/appointmentService'
import type { BoardAppointment } from '../../types/appointment'
import { todayInClinic } from '../../utils/clinicTime'
import BookingDialog from './BookingDialog'
import CheckInPanel from './CheckInPanel'
import ReasonDialog from './ReasonDialog'
import RescheduleDialog from './RescheduleDialog'

type Open = { kind: 'book' } | { kind: Exclude<AgendaAction, 'checkIn'>; appointment: BoardAppointment } | null

/** Reception books, moves and checks in patients; the day follows every change live. */
export default function ReceptionPage() {
  const [date, setDate] = useState(todayInClinic)
  const [open, setOpen] = useState<Open>(null)
  const [saved, setSaved] = useState<string | null>(null)
  const liveVersion = useAgendaVersion(BOARD_STREAM, true)
  const board = useRemoteData(() => listDayBoard(date), date, liveVersion)
  const action = useReceptionAction()

  async function checkIn(kind: 'checkIn' | 'code', work: () => Promise<unknown>) {
    setSaved(null)
    if (await action.run(kind, work, 'Check-in registrado.')) board.reload()
  }

  function act(next: AgendaAction, appointment: BoardAppointment) {
    action.clear()
    setSaved(null)
    if (next === 'checkIn') void checkIn('checkIn', () => checkInById(appointment.id))
    else setOpen({ kind: next, appointment })
  }

  function done(message: string) {
    setOpen(null)
    setSaved(message)
    board.reload()
  }

  const close = () => setOpen(null)

  return (
    <section className="content-card">
      <PageHeader title="Recepción" subtitle="Reserva, reprograma y registra la llegada de los pacientes." />

      <CheckInPanel busy={action.busy} onCode={(code) => void checkIn('code', () => checkInByCode(code))} />

      <div className="reception-toolbar">
        <TextField id="board-date" label="Fecha" type="date" value={date}
          onChange={(event) => setDate(event.target.value || todayInClinic())} />
        <Button className="btn btn-primary" onClick={() => { action.clear(); setSaved(null); setOpen({ kind: 'book' }) }}>
          Nueva cita
        </Button>
      </div>

      <SuccessNotice message={action.notice || saved} />
      <FormError message={action.error} />

      {board.state.status === 'loading' && <Loading />}
      {board.state.status === 'error' && <LoadError message={board.state.message} onRetry={board.reload} />}
      {board.state.status === 'ready' && (board.state.data.length === 0
        ? <p className="field-hint">No hay citas para esta fecha.</p>
        : <AgendaTable appointments={board.state.data} busy={action.busy} onAction={act} />)}

      {open?.kind === 'book' && (
        <BookingDialog liveVersion={liveVersion} onClose={close} onBooked={() => done('Cita registrada.')} />
      )}
      {open?.kind === 'reschedule' && (
        <RescheduleDialog appointment={open.appointment} liveVersion={liveVersion} onClose={close}
          onMoved={() => done('Cita reprogramada.')} />
      )}
      {(open?.kind === 'correct' || open?.kind === 'notAttended') && (
        <ReasonDialog
          title={open.kind === 'correct' ? 'Corregir inasistencia' : 'Marcar como no atendida'}
          save={(reason) => (open.kind === 'correct' ? correctNoShow : markNotAttended)(open.appointment.id, reason)}
          onClose={close} onSaved={() => done('Cambio registrado.')} />
      )}
    </section>
  )
}
