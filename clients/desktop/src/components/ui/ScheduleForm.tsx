import type { FormEvent } from 'react'
import { DAYS, type DayRanges } from '../../utils/scheduleForm'
import Button from './Button'
import { FormError } from './Feedback'

interface ScheduleFormProps {
  week: DayRanges
  dayErrors: Record<number, string>
  formError: string | null
  saving: boolean
  changedElsewhere: boolean
  onChangeRange: (day: number, index: number, field: 'start' | 'end', value: string) => void
  onAddRange: (day: number) => void
  onRemoveRange: (day: number, index: number) => void
  onSubmit: (event: FormEvent) => void
  onCancel: () => void
}

export default function ScheduleForm({ week, dayErrors, formError, saving, changedElsewhere, onChangeRange, onAddRange, onRemoveRange, onSubmit, onCancel }: ScheduleFormProps) {
  return (
    <form onSubmit={onSubmit} noValidate>
      <FormError message={formError} />
      {changedElsewhere && (
        <p className="field-error" role="status">El horario cambió en otro equipo. Si guardas, reemplazarás esos cambios.</p>
      )}
      <div className="schedule-editor">
        {DAYS.map(({ day, label }) => (
          <fieldset key={day} className="schedule-day">
            <legend>{label}</legend>
            {week[day].length === 0 && <p className="field-hint">Sin atención</p>}
            {week[day].map((range, index) => (
              <div key={index} className="schedule-range">
                <label className="visually-hidden" htmlFor={`start-${day}-${index}`}>{label}: hora de inicio {index + 1}</label>
                <input id={`start-${day}-${index}`} type="time" value={range.start}
                  onChange={(event) => onChangeRange(day, index, 'start', event.target.value)} />
                <span aria-hidden="true">a</span>
                <label className="visually-hidden" htmlFor={`end-${day}-${index}`}>{label}: hora de fin {index + 1}</label>
                <input id={`end-${day}-${index}`} type="time" value={range.end}
                  onChange={(event) => onChangeRange(day, index, 'end', event.target.value)} />
                <Button className="btn btn-small" onClick={() => onRemoveRange(day, index)}
                  aria-label={`Quitar tramo ${index + 1} de ${label}`}>Quitar</Button>
              </div>
            ))}
            {dayErrors[day] && <p className="field-error" role="alert">{label}: {dayErrors[day]}</p>}
            <Button className="btn btn-small" onClick={() => onAddRange(day)}
              aria-label={`Agregar tramo a ${label}`}>Agregar tramo</Button>
          </fieldset>
        ))}
      </div>
      <div className="form-actions">
        <Button type="submit" className="btn btn-primary" disabled={saving}>{saving ? 'Guardando...' : 'Guardar horario'}</Button>
        <Button className="btn btn-secondary" disabled={saving} onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}
