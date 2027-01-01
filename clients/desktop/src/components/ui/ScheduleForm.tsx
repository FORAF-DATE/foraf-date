import type { FormEvent } from 'react'
import type { ClinicHours } from '../../types/schedule'
import { DAYS, type DayRanges } from '../../utils/scheduleForm'
import Button from './Button'
import { FormError } from './Feedback'

interface ScheduleFormProps {
  hours: ClinicHours
  week: DayRanges
  dates: Record<number, string>
  formError: string | null
  saving: boolean
  changedElsewhere: boolean
  onToggleDay: (day: number) => void
  onSubmit: (event: FormEvent) => void
  onCancel: () => void
}

export default function ScheduleForm({ hours, week, dates, formError, saving, changedElsewhere, onToggleDay, onSubmit, onCancel }: ScheduleFormProps) {
  return (
    <form onSubmit={onSubmit} noValidate>
      <FormError message={formError} />
      {changedElsewhere && (
        <p className="field-error" role="status">El horario cambió en otro equipo. Si guardas, reemplazarás esos cambios.</p>
      )}
      <fieldset className="schedule-day">
        <legend>Días que atiendes, de {hours.opening} a {hours.closing}</legend>
        {DAYS.map(({ day, label }) => (
          <label key={day} className="schedule-range">
            <input type="checkbox" checked={week[day].length > 0} onChange={() => onToggleDay(day)} />
            {label} <span className="field-hint">{dates[day]}</span>
          </label>
        ))}
      </fieldset>
      <div className="form-actions">
        <Button type="submit" className="btn btn-primary" disabled={saving}>{saving ? 'Guardando...' : 'Guardar horario'}</Button>
        <Button className="btn btn-secondary" disabled={saving} onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}
