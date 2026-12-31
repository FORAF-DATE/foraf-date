import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import Notice from '../../components/ui/Notice'
import OptionList from '../../components/ui/OptionList'
import { useAvailabilityNotices, useServiceNotices } from '../../hooks/useAvailabilityNotices'
import { useKept } from '../../hooks/useKept'
import { useLoaded } from '../../hooks/useLoaded'
import { getAvailability, getSpecialists } from '../../services/bookingService'
import { addDays, todayInClinic } from '../../utils/clinicTime'
import type { Appointment } from '../../types/booking'
import SlotSection from '../booking/SlotSection'

const DAYS_SHOWN = 7

interface RescheduleSectionProps {
  appointment: Appointment
  busy: boolean
  error: string
  onError: (message: string) => void
  onConfirm: (specialistId: string, startAt: string) => void
  onClose: () => void
  onSessionLost: () => void
}

/** The new time of an appointment, with the same or another specialist of its service. */
export default function RescheduleSection(props: RescheduleSectionProps) {
  const { appointment, busy, error, onError, onConfirm, onClose, onSessionLost } = props
  const [specialistId, setSpecialistId] = useKept(`specialist:${appointment.id}`, appointment.specialistId)
  const [from, setFrom] = useKept(`from:${appointment.id}`, todayInClinic)
  const [startAt, setStartAt] = useKept(`startAt:${appointment.id}`, '')
  const specialists = useLoaded(appointment.serviceId, () => getSpecialists(appointment.serviceId), onSessionLost)
  // The specialist of the appointment may have been deactivated: then another has to be chosen first.
  const available = specialists.data?.some(({ id }) => id === specialistId) ?? false
  const slots = useLoaded(
    available && from ? `${specialistId}|${from}` : null,
    () => getAvailability(appointment.serviceId, specialistId, from, addDays(from, DAYS_SHOWN - 1), appointment.id),
    onSessionLost,
  )
  const reloadOffer = () => {
    specialists.reload()
    slots.reload()
  }
  useAvailabilityNotices(reloadOffer)
  // Also sent once the catalog has applied a specialist's change, which the notice above can come before.
  useServiceNotices(reloadOffer)
  // A time that is no longer offered cannot stay chosen.
  const chosen = slots.data?.some((slot) => slot.start === startAt) ? startAt : ''

  function confirm() {
    if (chosen) onConfirm(specialistId, chosen)
    else onError('Selecciona el nuevo horario.')
  }

  return (
    <>
      <section className="profile-overview">
        <h2>Especialista</h2>
        {specialists.error && <FormError message={specialists.error} />}
        {specialists.data?.length === 0 && <p>No hay especialistas para este servicio.</p>}
        {specialists.data && specialists.data.length > 0 && !available && (
          <Notice>El especialista de tu cita ya no está disponible. Elige otro.</Notice>
        )}
        {specialists.data && (
          <OptionList
            options={specialists.data.map(({ id, fullName }) => ({ id, label: fullName }))}
            selectedId={specialistId}
            onSelect={(id) => { setSpecialistId(id); setStartAt('') }}
          />
        )}
      </section>
      {/* Without a specialist there are no times to offer, and the reason is already above. */}
      {available && (
        <SlotSection title="Nuevo horario" slots={slots.data} error={slots.error} onRetry={slots.reload} from={from}
          onFromChange={setFrom} disabled={busy} selected={chosen}
          onSelect={(slot) => { setStartAt(slot.start); onError('') }} />
      )}
      <FormError message={error} />
      <div className="button-row">
        {available && (
          <Button disabled={busy} onClick={confirm}>{busy ? 'Reprogramando…' : 'Confirmar nuevo horario'}</Button>
        )}
        <Button className="secondary-button" disabled={busy} onClick={onClose}>Volver</Button>
      </div>
    </>
  )
}
