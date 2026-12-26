import { useState } from 'react'
import { useOutletContext } from 'react-router-dom'
import AgendaTable, { CONSULTATION, READ_ONLY, type AgendaAction } from '../../components/ui/AgendaTable'
import { FormError, Loading, SuccessNotice } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import PageHeader from '../../components/ui/PageHeader'
import SelectField from '../../components/ui/SelectField'
import TextField from '../../components/ui/TextField'
import WaitingQueue from '../../components/ui/WaitingQueue'
import { useLiveBoard } from '../../hooks/useLiveBoard'
import { useReceptionAction } from '../../hooks/useReceptionAction'
import { useRemoteData } from '../../hooks/useRemoteData'
import { completeConsultation, readDayAgenda, startConsultation } from '../../services/appointmentService'
import type { BoardAppointment } from '../../types/appointment'
import type { StaffSignInResponse } from '../../types/staff'
import { appointmentStatusLabel } from '../../utils/appointmentStatus'
import { todayInClinic } from '../../utils/clinicTime'
import { isOphthalmologist } from '../../utils/roles'

const SHOWN_STATUSES = ['CONFIRMED', 'CHECKED_IN', 'IN_CONSULTATION', 'COMPLETED', 'CANCELLED', 'NO_SHOW',
  'NOT_ATTENDED']

/** The day as it happens: the board and the waiting queue, or the specialist's own agenda. */
export default function AgendaPage() {
  const own = isOphthalmologist(useOutletContext<StaffSignInResponse>().role)
  const [date, setDate] = useState(todayInClinic)
  const [specialistId, setSpecialistId] = useState('')
  const [status, setStatus] = useState('')
  const live = useLiveBoard()
  const agenda = useRemoteData(() => readDayAgenda(date), date, live.version)
  const action = useReceptionAction()

  async function consult(next: AgendaAction, appointment: BoardAppointment) {
    const starting = next === 'start'
    const done = await action.run('consult',
      () => (starting ? startConsultation : completeConsultation)(appointment.id),
      starting ? 'Consulta iniciada.' : 'Consulta finalizada.')
    if (done) agenda.reload()
  }

  function content() {
    if (agenda.state.status === 'loading') return <Loading />
    if (agenda.state.status === 'error') return <LoadError message={agenda.state.message} onRetry={agenda.reload} />
    const { dayBoard, waitingQueue } = agenda.state.data
    const specialists = new Map(dayBoard.map((item) => [item.specialistId, item.specialistName ?? 'Sin nombre']))
    const shown = dayBoard.filter((item) =>
      (!specialistId || item.specialistId === specialistId) && (!status || item.status === status))
    return (
      <>
        <div className="agenda-filters">
          {!own && (
            <SelectField id="agenda-specialist" label="Especialista" placeholder="Todos" value={specialistId}
              options={Array.from(specialists, ([value, label]) => ({ value, label }))}
              onChange={(event) => setSpecialistId(event.target.value)} />
          )}
          <SelectField id="agenda-status" label="Estado" placeholder="Todos" value={status}
            options={SHOWN_STATUSES.map((value) => ({ value, label: appointmentStatusLabel(value) }))}
            onChange={(event) => setStatus(event.target.value)} />
        </div>
        {dayBoard.length === 0 && <p className="field-hint">No hay citas para esta fecha.</p>}
        {dayBoard.length > 0 && shown.length === 0 && <p className="field-hint">Ningún resultado coincide con los filtros.</p>}
        {shown.length > 0 && (
          <AgendaTable appointments={shown} busy={action.busy} actions={own ? CONSULTATION : READ_ONLY}
            onAction={(next, appointment) => void consult(next, appointment)} />
        )}
        <WaitingQueue waiting={waitingQueue.filter((item) => !specialistId || item.specialistId === specialistId)} />
      </>
    )
  }

  return (
    <section className="content-card">
      <PageHeader title={own ? 'Mi agenda' : 'Agenda del día'}
        subtitle={own ? 'Tus citas y los pacientes que ya llegaron.' : 'Las citas y la fila de espera, en vivo.'} />
      {live.lost && <FormError message="Se perdió la conexión en vivo. Reintentando…" />}
      <div className="agenda-filters">
        <TextField id="agenda-date" label="Fecha" type="date" value={date}
          onChange={(event) => setDate(event.target.value || todayInClinic())} />
      </div>
      <SuccessNotice message={action.notice} />
      <FormError message={action.error} />
      {content()}
    </section>
  )
}
