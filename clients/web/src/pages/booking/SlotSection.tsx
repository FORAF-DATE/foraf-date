import Button from '../../components/ui/Button'
import FormError from '../../components/ui/FormError'
import SlotPicker from '../../components/ui/SlotPicker'
import TextField from '../../components/ui/TextField'
import { todayInClinic } from '../../utils/clinicTime'
import type { Slot } from '../../types/booking'

interface SlotSectionProps {
  title: string
  slots: Slot[] | null
  error: string
  onRetry: () => void
  from: string
  onFromChange: (from: string) => void
  disabled: boolean
  selected?: string
  onSelect: (slot: Slot) => void
}

/** The free times of a specialist during the week that starts on the chosen date. */
export default function SlotSection({ title, slots, error, onRetry, from, onFromChange, disabled, selected, onSelect }: SlotSectionProps) {
  return (
    <section className="profile-overview">
      <h2>{title}</h2>
      <TextField id="booking-from" label="Desde" name="from" type="date" min={todayInClinic()} value={from}
        onChange={(event) => onFromChange(event.target.value)} />
      {error && (
        <>
          <FormError message={error} />
          <Button className="profile-action" onClick={onRetry}>Reintentar</Button>
        </>
      )}
      {!error && !slots && from && <p>Buscando horarios…</p>}
      {slots?.length === 0 && <p>No hay horarios disponibles en estas fechas.</p>}
      {slots && <SlotPicker slots={slots} selected={selected} disabled={disabled} onSelect={onSelect} />}
    </section>
  )
}
