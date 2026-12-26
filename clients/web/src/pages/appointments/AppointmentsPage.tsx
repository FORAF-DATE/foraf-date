import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { PATHS } from '../../config/paths'
import AppointmentList from '../../components/ui/AppointmentList'
import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import Notice from '../../components/ui/Notice'
import { useAvailabilityNotices } from '../../hooks/useAvailabilityNotices'
import { useLoaded } from '../../hooks/useLoaded'
import { getAppointment, getMyAppointments } from '../../services/bookingService'
import { isUpcoming } from '../../utils/appointmentStatus'
import AppointmentDetail from './AppointmentDetail'

const LOAD_ERROR = 'No pudimos cargar tus citas. Inténtalo nuevamente.'

/** "Mis citas": upcoming and past appointments, kept up to date while the screen is open. */
export default function AppointmentsPage() {
  const navigate = useNavigate()
  const onSessionLost = () => {
    navigate(PATHS.signIn, { replace: true, state: { message: 'Inicia sesión para continuar.' } })
  }
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [done, setDone] = useState('')
  const list = useLoaded('mine', getMyAppointments, onSessionLost)
  const detail = useLoaded(selectedId, () => getAppointment(selectedId ?? ''), onSessionLost)

  function reload() {
    list.reload()
    detail.reload()
  }
  useAvailabilityNotices(reload)

  function select(id: string | null) {
    setDone('')
    setSelectedId(id)
  }

  function content() {
    if (selectedId) {
      if (detail.data?.id === selectedId) {
        return (
          <AppointmentDetail key={selectedId} appointment={detail.data} onBack={() => select(null)}
            onChanged={(message) => { setDone(message); reload() }} onSessionLost={onSessionLost} />
        )
      }
      if (!detail.error) return <p>Cargando…</p>
      return (
        <>
          <FormError message={detail.error} />
          <Button className="profile-action" onClick={() => select(null)}>Volver</Button>
        </>
      )
    }
    if (list.error && !list.data) {
      return (
        <>
          <FormError message={LOAD_ERROR} />
          <Button className="profile-action" onClick={list.reload}>Reintentar</Button>
        </>
      )
    }
    if (!list.data) return <p>Cargando tus citas…</p>
    if (list.data.length === 0) return <p>Todavía no tienes citas.</p>
    return (
      <>
        <AppointmentList title="Próximas" onSelect={select}
          appointments={list.data.filter(isUpcoming).reverse()} />
        <AppointmentList title="Anteriores" onSelect={select}
          appointments={list.data.filter((appointment) => !isUpcoming(appointment))} />
      </>
    )
  }

  return (
    <>
      <header className="patient-section-header">
        <h1>Mis citas</h1>
        <p className="subtitle">Consulta, reprograma o cancela tus citas.</p>
      </header>
      <div className="booking">
        {done && <Notice>{done}</Notice>}
        {content()}
      </div>
    </>
  )
}
