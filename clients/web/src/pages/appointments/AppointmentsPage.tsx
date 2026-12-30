import { useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { PATHS } from '../../config/paths'
import AppointmentList from '../../components/ui/AppointmentList'
import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import Notice from '../../components/ui/Notice'
import { useAvailabilityNotices } from '../../hooks/useAvailabilityNotices'
import { useKept } from '../../hooks/useKept'
import { useLoaded } from '../../hooks/useLoaded'
import { getAppointment, getMyAppointments } from '../../services/bookingService'
import { isNotAttended, isUpcoming } from '../../utils/appointmentStatus'
import AppointmentDetail from './AppointmentDetail'
import type { Appointment, BookingPoint } from '../../types/booking'

const LOAD_ERROR = 'No pudimos cargar tus citas. Inténtalo nuevamente.'

/** "Mis citas": upcoming and past appointments, kept up to date while the screen is open. */
export default function AppointmentsPage() {
  const navigate = useNavigate()
  const onSessionLost = () => {
    navigate(PATHS.signIn, { replace: true, state: { message: 'Inicia sesión para continuar.' } })
  }
  // A slot just taken in «Reservar» opens here to be paid.
  const fresh = (useLocation().state as { fresh?: BookingPoint & { id: string } } | null)?.fresh
  const [selectedId, setSelectedId] = useKept<string | null>('appointment', fresh?.id ?? null)
  const [rescheduling, setRescheduling] = useKept('rescheduling', false)
  const [done, setDone] = useState('')
  const list = useLoaded('mine', getMyAppointments, onSessionLost)
  const detail = useLoaded(selectedId, () => getAppointment(selectedId ?? ''), onSessionLost)

  function reload() {
    list.reload()
    detail.reload()
  }
  useAvailabilityNotices(reload)

  function select(id: string | null, reschedule = false) {
    setDone('')
    setRescheduling(reschedule)
    setSelectedId(id)
  }

  function content() {
    if (selectedId) {
      if (detail.data?.id === selectedId) {
        return (
          <AppointmentDetail key={selectedId} appointment={detail.data} rescheduling={rescheduling} onBack={() => select(null)}
            onChanged={(message) => { setDone(message); reload() }} onSessionLost={onSessionLost}
            onPaymentCancelled={fresh?.id === selectedId
              ? () => navigate(PATHS.booking, { state: { back: fresh } })
              : undefined} />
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
    // A not attended appointment is still pending: the patient has to give it a new time.
    const pending = (appointment: Appointment) => isUpcoming(appointment) || isNotAttended(appointment)
      || appointment.status === 'HELD'
    return (
      <>
        <AppointmentList title="Próximas" onSelect={select} onReschedule={(id) => select(id, true)}
          appointments={list.data.filter(pending).reverse()} />
        <AppointmentList title="Anteriores" onSelect={select} onReschedule={(id) => select(id, true)}
          appointments={list.data.filter((appointment) => !pending(appointment))} />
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
