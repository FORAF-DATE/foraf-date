import Button from './Button'
import { formatDay, formatTime } from '../../utils/clinicTime'
import type { Slot } from '../../types/booking'

interface SlotPickerProps {
  slots: Slot[]
  disabled: boolean
  selected?: string
  onSelect: (slot: Slot) => void
}

/** Free times grouped by day. */
export default function SlotPicker({ slots, disabled, selected, onSelect }: SlotPickerProps) {
  const days = new Map<string, Slot[]>()
  slots.forEach((slot) => {
    const day = formatDay(slot.start)
    days.set(day, [...(days.get(day) ?? []), slot])
  })

  return (
    <>
      {Array.from(days, ([day, times]) => (
        <div key={day} className="booking-day">
          <h3>{day}</h3>
          <div className="booking-times">
            {times.map((slot) => (
              <Button key={slot.start} className="booking-time" aria-pressed={slot.start === selected}
                disabled={disabled} onClick={() => onSelect(slot)}>
                {formatTime(slot.start)}
              </Button>
            ))}
          </div>
        </div>
      ))}
    </>
  )
}
