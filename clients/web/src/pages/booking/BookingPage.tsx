import { useLocation, useNavigate } from 'react-router-dom'
import { PATHS } from '../../config/paths'
import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import Notice from '../../components/ui/Notice'
import OptionList from '../../components/ui/OptionList'
import { useAvailabilityNotices, useServiceNotices } from '../../hooks/useAvailabilityNotices'
import { useBooking } from '../../hooks/useBooking'
import { useKept } from '../../hooks/useKept'
import { useLoaded } from '../../hooks/useLoaded'
import { usePayOnAppointment } from '../../hooks/usePayOnAppointment'
import { usePatientProfile } from '../../hooks/usePatientProfile'
import { useWithdrawn } from '../../hooks/useWithdrawn'
import { getAvailability, getServices, getSpecialists } from '../../services/bookingService'
import { addDays, todayInClinic } from '../../utils/clinicTime'
import { PAYMENT_MESSAGES } from '../../utils/paymentMessages'
import type { BookingPoint } from '../../types/booking'
import HoldSection from './HoldSection'
import SlotSection from './SlotSection'

const DAYS_SHOWN = 7

/** "Reservar cita": service, specialist and time, then a confirmation before the hold runs out. */
export default function BookingPage() {
  const navigate = useNavigate()
  const onSessionLost = () => {
    navigate(PATHS.signIn, { replace: true, state: { message: 'Inicia sesión para continuar.' } })
  }
  // Coming back from a cancelled payment, the same times are shown again.
  const back = (useLocation().state as { back?: BookingPoint } | null)?.back
  const [from, setFrom] = useKept('from', () => back?.from ?? todayInClinic())
  const profile = usePatientProfile(onSessionLost)
  const booking = useBooking(onSessionLost, () => slots.reload(), back)
  const { service, specialist, hold, keep } = booking
  const services = useLoaded('services', getServices, onSessionLost)
  const specialists = useLoaded(service?.id ?? null, () => getSpecialists(service?.id ?? ''), onSessionLost)
  const slots = useLoaded(
    service && specialist && from ? `${service.id}|${specialist.id}|${from}` : null,
    () => getAvailability(service?.id ?? '', specialist?.id ?? '', from, addDays(from, DAYS_SHOWN - 1)),
    onSessionLost,
  )
  const reloadOffer = () => {
    specialists.reload()
    slots.reload()
  }
  useAvailabilityNotices(reloadOffer)
  // Also sent once the catalog has applied a specialist's change, which the notice above can come before.
  useServiceNotices(() => {
    services.reload()
    reloadOffer()
  })
  usePayOnAppointment(hold, service, specialist, from, keep)
  const withdrawal = useWithdrawn(service, services.data, () => {
    if (!hold && !booking.confirmed) booking.restart(null, null)
  })
  // A specialist deactivated meanwhile sends the patient back to choose another, without their times.
  const gone = useWithdrawn(specialist, specialists.data, () => {
    if (!hold && !booking.confirmed) booking.restart(service, null)
  })

  function content() {
    if (profile.status === 'loading') return <p>Cargando…</p>
    if (profile.status === 'error') {
      return (
        <>
          <FormError message={profile.lookupError} />
          <Button className="profile-action" onClick={profile.reload}>Reintentar</Button>
        </>
      )
    }
    if (profile.status === 'missing') {
      return (
        <section className="profile-overview">
          <p>Completa tu perfil para poder reservar.</p>
          <Button className="profile-action" onClick={() => navigate(PATHS.profile)}>Ir a Mis datos</Button>
        </section>
      )
    }
    if (booking.confirmed) {
      return (
        <>
          <Notice>Tu cita quedó confirmada.</Notice>
          <Button className="profile-action" onClick={() => booking.restart(null, null)}>Reservar otra cita</Button>
        </>
      )
    }
    if (hold?.paymentRequired) return <p>Cargando…</p>
    if (hold && service && specialist) {
      return (
        <>
          <FormError message={booking.error} />
          <HoldSection hold={hold} serviceName={service.name} specialistName={specialist.fullName}
            busy={booking.busy} onConfirm={booking.confirm} onRelease={booking.release} />
        </>
      )
    }
    if (!service) {
      return (
        <section className="profile-overview">
          <h2>1. Servicio</h2>
          {withdrawal.withdrawn && <Notice>El servicio que elegiste ya no está disponible. Elige otro.</Notice>}
          {services.error && (
            <>
              <FormError message={services.error} />
              <Button className="profile-action" onClick={services.reload}>Reintentar</Button>
            </>
          )}
          {!services.error && !services.data && <p>Cargando servicios…</p>}
          {services.data && (
            <OptionList
              options={services.data.map(({ id, name, description }) => ({ id, label: name, detail: description }))}
              onSelect={(id) => {
                withdrawal.dismiss()
                booking.restart(services.data?.find((item) => item.id === id) ?? null, null)
              }}
            />
          )}
        </section>
      )
    }
    if (!specialist) {
      return (
        <section className="profile-overview">
          <h2>2. Especialista</h2>
          <p className="booking-chosen">{service.name}</p>
          {gone.withdrawn && <Notice>El especialista que elegiste ya no está disponible.</Notice>}
          {specialists.error && (
            <>
              <FormError message={specialists.error} />
              <Button className="profile-action" onClick={specialists.reload}>Reintentar</Button>
            </>
          )}
          {!specialists.error && !specialists.data && <p>Cargando especialistas…</p>}
          {specialists.data?.length === 0 && <p>No hay especialistas para este servicio.</p>}
          {specialists.data && (
            <OptionList
              options={specialists.data.map(({ id, fullName }) => ({ id, label: fullName }))}
              onSelect={(id) => {
                gone.dismiss()
                booking.restart(service, specialists.data?.find((item) => item.id === id) ?? null)
              }}
            />
          )}
          <Button className="secondary-button booking-back" onClick={() => {
            gone.dismiss()
            booking.restart(null, null)
          }}>Atrás</Button>
        </section>
      )
    }
    return (
      <>
        {back && !hold && specialists.data?.some(({ id }) => id === specialist.id) && (
          <Notice>{PAYMENT_MESSAGES.cancelled}</Notice>
        )}
        <FormError message={booking.error} />
        <SlotSection title="3. Horario" slots={slots.data} error={slots.error} onRetry={slots.reload} from={from}
          onFromChange={setFrom} disabled={booking.busy} onSelect={booking.take}
          chosen={`${service.name} · ${specialist.fullName}`}
          onBack={() => booking.restart(service, null)} />
      </>
    )
  }

  return (
    <>
      <header className="patient-section-header">
        <h1>Reservar cita</h1>
        <p className="subtitle">Elige el servicio, el especialista y el horario.</p>
      </header>
      <div className="booking">{content()}</div>
    </>
  )
}
