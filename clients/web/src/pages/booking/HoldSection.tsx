import Button from '../../components/ui/Button'
import NoChangeWarning from '../../components/ui/NoChangeWarning'
import { useCountdown } from '../../hooks/useCountdown'
import { formatCountdown, formatDay, formatTime } from '../../utils/clinicTime'
import type { Hold } from '../../types/booking'

interface HoldSectionProps {
  hold: Hold
  serviceName: string
  specialistName: string
  busy: boolean
  onConfirm: () => void
  onRelease: () => void
}

/** The held slot, waiting to be confirmed before its time runs out. */
export default function HoldSection({ hold, serviceName, specialistName, busy, onConfirm, onRelease }: HoldSectionProps) {
  const seconds = useCountdown(hold)
  const expired = seconds === 0

  return (
    <section className="profile-overview">
      <h2>Confirma tu cita</h2>
      <p>{serviceName} con {specialistName}</p>
      <p>{formatDay(hold.startAt)}, {formatTime(hold.startAt)}</p>
      {!expired && <NoChangeWarning hold={hold} />}
      <p role="status">
        {expired
          ? 'Se venció el tiempo para confirmar. Elige el horario nuevamente.'
          : `Tienes ${formatCountdown(seconds)} para confirmar.`}
      </p>
      <div className="button-row">
        {!expired && (
          <Button disabled={busy} onClick={onConfirm}>{busy ? 'Confirmando…' : 'Confirmar cita'}</Button>
        )}
        <Button className="secondary-button" disabled={busy} onClick={onRelease}>Elegir otro horario</Button>
      </div>
    </section>
  )
}
