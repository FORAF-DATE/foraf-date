import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import Button from '../../components/ui/Button'
import { Loading, SuccessNotice } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import PageHeader from '../../components/ui/PageHeader'
import { PATHS } from '../../config/paths'
import { useLiveRecords } from '../../hooks/useLiveRecords'
import { useRemoteData } from '../../hooks/useRemoteData'
import { readAppointmentRecord, readHistory } from '../../services/recordService'
import { getOwnSpecialist } from '../../services/specialistService'
import type { HistoryEntry } from '../../types/record'
import { appointmentStatusLabel } from '../../utils/appointmentStatus'
import { dateTimeInClinic } from '../../utils/clinicTime'
import { ApiProblemError } from '../../utils/errors'
import ConsultationDetail from './ConsultationDetail'
import ConsultationForm from './ConsultationForm'
import PatientOrders from './PatientOrders'

/** The patient of an appointment: their appointments, newest first, and the record of the chosen one. */
async function read(appointmentId: string) {
  try {
    const opened = await readAppointmentRecord(appointmentId)
    const [entries, own] = await Promise.all([readHistory(opened.appointment.patientId), getOwnSpecialist()])
    return { entries, own: own.id, forbidden: false }
  } catch (failure) {
    if (failure instanceof ApiProblemError && failure.status === 403) {
      return { entries: [], own: '', forbidden: true }
    }
    throw failure
  }
}

function recordState({ record }: HistoryEntry) {
  if (!record) return 'Sin consulta'
  return record.signed ? 'Consulta firmada' : 'Borrador'
}

export default function HistoryPage() {
  const { appointmentId = '' } = useParams()
  // The appointment whose detail is shown, or null while the list of appointments is.
  const [chosen, setChosen] = useState<string | null>(appointmentId)
  // `refresh` reads again without hiding what is on screen.
  const { version, refresh } = useLiveRecords()
  const [signed, setSigned] = useState(false)
  const history = useRemoteData(() => read(appointmentId), appointmentId, version)

  const show = (id: string | null) => {
    setChosen(id)
    setSigned(false)
  }

  function content() {
    if (history.state.status === 'loading') return <Loading />
    if (history.state.status === 'error') {
      return <LoadError message="No se pudo cargar el historial." onRetry={history.reload} />
    }
    const { entries, own, forbidden } = history.state.data
    if (forbidden) return <p className="form-error" role="alert">No tiene acceso al historial de este paciente.</p>
    if (entries.length === 0) return <p className="field-hint">Este paciente aún no tiene citas.</p>
    const selected = entries.find((entry) => entry.appointment.appointmentId === chosen)
    // A draft left behind when the consultation ended can still be signed by its author.
    const pending = selected?.record && !selected.record.signed && selected.record.specialistId === own
    if (!selected) {
      return (
        <div className="table-wrap">
          <table className="data-table">
            <caption className="visually-hidden">Citas del paciente</caption>
            <thead>
              <tr>
                <th scope="col">Fecha</th>
                <th scope="col">Servicio</th>
                <th scope="col">Especialista</th>
                <th scope="col">Estado</th>
                <th scope="col">Consulta</th>
                <th scope="col"><span className="visually-hidden">Acciones</span></th>
              </tr>
            </thead>
            <tbody>
              {entries.map((entry) => (
                <tr key={entry.appointment.appointmentId}>
                  <td>{dateTimeInClinic(entry.appointment.startAt)}</td>
                  <td>{entry.appointment.serviceName ?? '—'}</td>
                  <td>{entry.appointment.specialistName ?? '—'}</td>
                  <td>{appointmentStatusLabel(entry.appointment.status)}</td>
                  <td>{recordState(entry)}</td>
                  <td className="row-actions">
                    <Button className="btn btn-small"
                      aria-label={`Ver detalle: ${dateTimeInClinic(entry.appointment.startAt)}`}
                      onClick={() => show(entry.appointment.appointmentId)}>
                      Ver detalle
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )
    }
    return (
      <>
        <section className="profile-section">
          <h2>Detalle de la cita</h2>
          <p className="field-hint">
            {dateTimeInClinic(selected.appointment.startAt)} · {selected.appointment.serviceName ?? '—'} ·{' '}
            {appointmentStatusLabel(selected.appointment.status)}
          </p>
          {selected.editable || pending ? (
            <ConsultationForm key={selected.appointment.appointmentId} entry={selected}
              onSaved={() => { setSigned(true); refresh() }} />
          ) : selected.record ? (
            <ConsultationDetail record={selected.record} canAddNotes={selected.record.specialistId === own}
              onSaved={refresh} />
          ) : (
            <p className="field-hint">Esta cita no tiene consulta registrada.</p>
          )}
        </section>
        <PatientOrders patientId={selected.appointment.patientId}
          appointmentId={selected.editable && selected.appointment.status === 'IN_CONSULTATION'
            ? selected.appointment.appointmentId : null} />
      </>
    )
  }

  return (
    <section className="content-card">
      <PageHeader title="Historia clínica" subtitle="Las citas del paciente y el detalle de cada consulta."
        action={chosen === null
          ? <Link className="btn btn-secondary" to={PATHS.agenda}>Volver a mi agenda</Link>
          : <Button className="btn btn-secondary" onClick={() => show(null)}>Volver al historial</Button>} />
      <SuccessNotice message={signed ? 'Consulta firmada.' : null} />
      {content()}
    </section>
  )
}
