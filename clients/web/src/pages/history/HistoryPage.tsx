import { useNavigate } from 'react-router-dom'
import { PATHS } from '../../config/paths'
import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import { useRecordNotices } from '../../hooks/useAvailabilityNotices'
import { useKept } from '../../hooks/useKept'
import { useLoaded } from '../../hooks/useLoaded'
import { getMyRecords } from '../../services/recordService'
import { formatDay, formatTime } from '../../utils/clinicTime'
import RecordDetail from './RecordDetail'

const LOAD_ERROR = 'No se pudo cargar su historial.'

/** "Mi historial": the patient's signed consultations, newest first. */
export default function HistoryPage() {
  const navigate = useNavigate()
  const onSessionLost = () => {
    navigate(PATHS.signIn, { replace: true, state: { message: 'Inicia sesión para continuar.' } })
  }
  const [selected, setSelected] = useKept<string | null>('record', null)
  const records = useLoaded('records', getMyRecords, onSessionLost)
  useRecordNotices(records.reload)

  function content() {
    if (selected) {
      return <RecordDetail id={selected} onBack={() => setSelected(null)} onSessionLost={onSessionLost} />
    }
    if (records.error && !records.data) {
      return (
        <>
          <FormError message={LOAD_ERROR} />
          <Button className="profile-action" onClick={records.reload}>Reintentar</Button>
        </>
      )
    }
    if (!records.data) return <p>Cargando su historial…</p>
    if (records.data.length === 0) return <p>Aún no tiene consultas registradas.</p>
    return (
      <ul className="booking-options">
        {records.data.map((record) => (
          <li key={record.id} className="profile-overview">
            <strong>{record.serviceName ?? 'Consulta'}</strong>
            <span>{formatDay(record.appointmentStart)}, {formatTime(record.appointmentStart)}</span>
            <span>{record.specialistName}</span>
            <span>{record.diagnosis}</span>
            <Button onClick={() => setSelected(record.id)}>Ver detalle</Button>
          </li>
        ))}
      </ul>
    )
  }

  return (
    <>
      <header className="patient-section-header">
        <h1>Mi historial</h1>
        <p className="subtitle">Sus consultas firmadas, diagnósticos y medicamentos.</p>
      </header>
      <div className="booking">{content()}</div>
    </>
  )
}
