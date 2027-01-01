import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import { useRecordNotices } from '../../hooks/useAvailabilityNotices'
import { useLoaded } from '../../hooks/useLoaded'
import { getMyRecord } from '../../services/recordService'
import { BookingError } from '../../utils/bookingError'
import { formatDay, formatTime } from '../../utils/clinicTime'

interface RecordDetailProps {
  id: string
  onBack: () => void
  onSessionLost: () => void
}

export default function RecordDetail({ id, onBack, onSessionLost }: RecordDetailProps) {
  // Another patient's record is answered as missing.
  const found = useLoaded(id, async () => {
    try {
      return { record: await getMyRecord(id) }
    } catch (failure) {
      if (failure instanceof BookingError && (failure.status === 403 || failure.status === 404)) {
        return { record: null }
      }
      throw failure
    }
  }, onSessionLost)
  // A note may be added while the patient is reading.
  useRecordNotices(found.reload)

  function content() {
    if (found.error && !found.data) {
      return (
        <>
          <FormError message="No se pudo cargar su historial." />
          <Button onClick={found.reload}>Reintentar</Button>
        </>
      )
    }
    if (!found.data) return <p>Cargando…</p>
    const { record } = found.data
    if (!record) return <FormError message="No encontramos esa consulta." />
    return (
      <>
        <h2>{record.serviceName ?? 'Consulta'}</h2>
        <p>{formatDay(record.appointmentStart)}, {formatTime(record.appointmentStart)} · {record.specialistName}</p>
        <h3>Motivo de consulta</h3>
        <p>{record.reason}</p>
        <h3>Diagnóstico</h3>
        <p>{record.diagnosis}</p>
        <h3>Medicamentos</h3>
        {record.prescription.length === 0 ? <p>No le recetaron medicamentos.</p> : (
          <ul>
            {record.prescription.map((item, index) => (
              <li key={index}>
                {[item.medication, item.dose, item.frequency, item.duration].filter(Boolean).join(' · ')}
              </li>
            ))}
          </ul>
        )}
        {record.instructions && (
          <>
            <h3>Indicaciones</h3>
            <p>{record.instructions}</p>
          </>
        )}
        {record.addenda.length > 0 && (
          <>
            <h3>Notas</h3>
            <ul>
              {record.addenda.map((added) => (
                <li key={added.id}>{formatDay(added.createdAt)}: {added.note}</li>
              ))}
            </ul>
          </>
        )}
      </>
    )
  }

  return (
    <section className="profile-overview">
      {content()}
      <Button className="secondary-button" onClick={onBack}>Volver</Button>
    </section>
  )
}
