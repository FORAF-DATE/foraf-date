import { useState } from 'react'
import { useOutletContext } from 'react-router-dom'
import { BOARD_STREAM } from '../../../shared/bridge'
import AgendaTable, { EXCEPTIONS, type AgendaAction } from '../../components/ui/AgendaTable'
import Button from '../../components/ui/Button'
import ConfirmDialog from '../../components/ui/ConfirmDialog'
import { FormError, Loading, SuccessNotice } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import PageHeader from '../../components/ui/PageHeader'
import TextField from '../../components/ui/TextField'
import { useAgendaVersion } from '../../hooks/useAgendaVersion'
import { useClinicClosed } from '../../hooks/useClinicClosed'
import { useKept } from '../../hooks/useKept'
import { useReceptionAction } from '../../hooks/useReceptionAction'
import { useRemoteData } from '../../hooks/useRemoteData'
import {
  cancelAppointment, checkInByCode, checkInById, listDayBoard, markLeft, markNotAttended,
} from '../../services/appointmentService'
import type { BoardAppointment } from '../../types/appointment'
import type { StaffSignInResponse } from '../../types/staff'
import { todayInClinic } from '../../utils/clinicTime'
import { isAdministrator } from '../../utils/roles'
import { matchesName } from '../../utils/search'
import BookingDialog from './BookingDialog'
import CheckInPanel from './CheckInPanel'
import ReasonDialog from './ReasonDialog'
import RescheduleDialog from './RescheduleDialog'

type Open = { kind: 'book' } | { kind: Exclude<AgendaAction, 'checkIn'>; appointment: BoardAppointment } | null

/**
 * Reception books, moves and checks in patients; administration moves or cancels past the patient's deadline.
 * The day follows every change live.
 */
export default function ReceptionPage() {
  const { role } = useOutletContext<StaffSignInResponse>()
  const exceptions = isAdministrator(role)
  const [name, setName] = useState('')
  const [date, setDate] = useKept('date', todayInClinic)
  const [open, setOpen] = useState<Open>(null)
  const [saved, setSaved] = useState<string | null>(null)
  const liveVersion = useAgendaVersion(BOARD_STREAM, true)
  const board = useRemoteData(() => listDayBoard(date), date, liveVersion)
  const action = useReceptionAction()
  const closed = useClinicClosed(liveVersion)
  const pendingReschedules = !exceptions && closed && date === todayInClinic()
    && board.state.status === 'ready' && board.state.data.some((item) => item.status === 'NOT_ATTENDED')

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

  function content() {
    if (board.state.status !== 'ready') return null
    if (board.state.data.length === 0) return <p className="field-hint">No hay citas para esta fecha.</p>
    const shown = board.state.data.filter((item) => matchesName(item.patientName, name))
    if (shown.length === 0) return <p className="field-hint">Ningún paciente coincide con la búsqueda.</p>
    return <AgendaTable appointments={shown} busy={action.busy} onAction={act}
      actions={exceptions ? EXCEPTIONS : undefined} />
  }

  return (
    <section className="content-card">
      <PageHeader title="Gestión de citas" subtitle={exceptions
        ? 'Reserva citas, o reprograma y cancela aunque haya pasado el plazo del paciente.'
        : 'Reserva, reprograma y registra la llegada de los pacientes.'} />

      {!exceptions && (
        <CheckInPanel name={name} onName={setName}
          onCode={(code) => void checkIn('code', () => checkInByCode(code))} />
      )}

      <div className="reception-toolbar">
        <TextField id="board-date" label="Fecha" type="date" value={date}
          onChange={(event) => setDate(event.target.value || todayInClinic())} />
        <Button className="btn btn-primary" onClick={() => { action.clear(); setSaved(null); setOpen({ kind: 'book' }) }}>
          Nueva cita
        </Button>
      </div>

      <SuccessNotice message={action.notice || saved} />
      <SuccessNotice message={pendingReschedules ? 'Tienes citas pendientes por reprogramar.' : null} />
      <FormError message={action.error} />

      {board.state.status === 'loading' && <Loading />}
      {board.state.status === 'error' && <LoadError message={board.state.message} onRetry={board.reload} />}
      {content()}

      {open?.kind === 'book' && (
        <BookingDialog liveVersion={liveVersion} onClose={close} onBooked={done} />
      )}
      {open?.kind === 'reschedule' && (
        <RescheduleDialog appointment={open.appointment} requireReason={exceptions} liveVersion={liveVersion}
          onClose={close}
          onMoved={() => done('Cita reprogramada.')} />
      )}
      {open?.kind === 'cancel' && (
        <ReasonDialog title="Cancelar cita" save={(reason) => cancelAppointment(open.appointment.id, reason)}
          onClose={close} onSaved={() => done('Cita cancelada.')} />
      )}
      {open?.kind === 'left' && (
        <ConfirmDialog title="El paciente se retiró"
          message={`${open.appointment.patientName ?? 'El paciente'} quedará como «No asistió» y podrá pedir el reembolso al administrador.`}
          confirmLabel="Confirmar" busy={action.busy} error={action.error}
          onConfirm={() => {
            void action.run('correct', () => markLeft(open.appointment.id), 'Cambio registrado.')
              .then((left) => { if (left) done('Cambio registrado.') })
          }}
          onCancel={close} />
      )}
      {open?.kind === 'notAttended' && (
        <ReasonDialog
          title="Marcar como no atendida"
          save={(reason) => markNotAttended(open.appointment.id, reason)}
          onClose={close} onSaved={() => done('Cambio registrado.')} />
      )}
    </section>
  )
}
