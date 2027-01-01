import { useNavigate, useOutletContext } from 'react-router-dom'
import AgendaTable, { CONSULTATION, type AgendaAction } from '../../components/ui/AgendaTable'
import { FormError, Loading, SuccessNotice } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import PageHeader from '../../components/ui/PageHeader'
import SelectField from '../../components/ui/SelectField'
import TextField from '../../components/ui/TextField'
import WaitingQueue from '../../components/ui/WaitingQueue'
import { PATHS } from '../../config/paths'
import { useKept } from '../../hooks/useKept'
import { useLiveBoard } from '../../hooks/useLiveBoard'
import { useReceptionAction } from '../../hooks/useReceptionAction'
import { useRemoteData } from '../../hooks/useRemoteData'
import { completeConsultation, readDayAgenda, startConsultation } from '../../services/appointmentService'
import { getOwnSpecialist } from '../../services/specialistService'
import { ApiProblemError } from '../../utils/errors'
import type { BoardAppointment } from '../../types/appointment'
import type { StaffSignInResponse } from '../../types/staff'
import { appointmentStatusLabel } from '../../utils/appointmentStatus'
import { todayInClinic } from '../../utils/clinicTime'
import { isOphthalmologist } from '../../utils/roles'

const SHOWN_STATUSES = ['CONFIRMED', 'CHECKED_IN', 'IN_CONSULTATION', 'COMPLETED', 'CANCELLED', 'NO_SHOW',
  'NOT_ATTENDED']

/** The day's agenda, or null for an ophthalmologist who has no specialist profile yet. */
async function readAgenda(date: string, own: boolean) {
  try {
    return await readDayAgenda(date)
  } catch (failure) {
    // The server cannot say whose agenda it is without a profile: ask only when it fails.
    const profileMissing = own && await getOwnSpecialist().then(() => false,
      (error: unknown) => error instanceof ApiProblemError && error.status === 404)
    if (profileMissing) return null
    throw failure
  }
}

/** Today as it happens, to look at: the board and the waiting queue. A specialist gets their own agenda. */
export default function AgendaPage() {
  const { role } = useOutletContext<StaffSignInResponse>()
  const own = isOphthalmologist(role)
  const [chosenDate, setDate] = useKept('date', todayInClinic)
  // Only a specialist looks at other days.
  const date = own ? chosenDate : todayInClinic()
  const [specialistId, setSpecialistId] = useKept('specialist', '')
  const [status, setStatus] = useKept('status', '')
  const live = useLiveBoard()
  const agenda = useRemoteData(() => readAgenda(date, own), date, live.version)
  const action = useReceptionAction()
  const navigate = useNavigate()

  async function act(next: AgendaAction, appointment: BoardAppointment) {
    action.clear()
    if (next === 'record') {
      navigate(`${PATHS.history}/${appointment.id}`)
      return
    }
    const starting = next === 'start'
    const done = await action.run('consult',
      () => (starting ? startConsultation : completeConsultation)(appointment.id),
      starting ? 'Consulta iniciada.' : 'Consulta finalizada.')
    if (done) agenda.reload()
  }

  function content() {
    if (agenda.state.status === 'loading') return <Loading />
    if (agenda.state.status === 'error') return <LoadError message={agenda.state.message} onRetry={agenda.reload} />
    if (!agenda.state.data) {
      return <p className="field-hint">Aún no tienes un perfil de especialista. Créalo en «Perfil» para ver tu agenda.</p>
    }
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
          <AgendaTable appointments={shown} busy={action.busy} actions={own ? CONSULTATION : {}}
            onAction={(next, appointment) => void act(next, appointment)} />
        )}
        <WaitingQueue waiting={waitingQueue.filter((item) => !specialistId || item.specialistId === specialistId)} />
      </>
    )
  }

  return (
    <section className="content-card">
      <PageHeader title={own ? 'Mi agenda' : 'Agenda del día'}
        subtitle={own ? 'Tus citas y los pacientes que ya llegaron.' : 'Las citas de hoy y la fila de espera, en vivo.'} />
      {live.lost && <FormError message="Se perdió la conexión en vivo. Reintentando…" />}
      {own && (
        <div className="agenda-filters">
          <TextField id="agenda-date" label="Fecha" type="date" value={date}
            onChange={(event) => setDate(event.target.value || todayInClinic())} />
        </div>
      )}
      <SuccessNotice message={action.notice} />
      <FormError message={action.error} />
      {content()}
    </section>
  )
}
