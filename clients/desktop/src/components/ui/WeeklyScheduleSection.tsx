import { useEffect, useState } from 'react'
import { useApiError } from '../../hooks/useApiError'
import { getWeeklySchedule, replaceWeeklySchedule } from '../../services/scheduleService'
import type { WeeklySchedule } from '../../types/schedule'
import {
  DAYS,
  DEFAULT_RANGE,
  describeDay,
  slotsFromWeek,
  validateWeek,
  weekFromSlots,
  type DayRanges,
} from '../../utils/scheduleForm'

type LoadState =
  | { status: 'loading' }
  | { status: 'ready'; schedule: WeeklySchedule }
  | { status: 'error'; message: string }

function sameHours(a: WeeklySchedule, b: WeeklySchedule): boolean {
  return JSON.stringify(weekFromSlots(a.schedules)) === JSON.stringify(weekFromSlots(b.schedules))
}

/**
 * The weekly attention hours of a specialist: shown read-only, edited on demand and saved as a whole. A new `version`
 * reloads them without touching what is being edited.
 */
export default function WeeklyScheduleSection({ specialistId, version, readOnly = false }: { specialistId: string; version: number; readOnly?: boolean }) {
  const describeError = useApiError()
  const [load, setLoad] = useState<LoadState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const [editing, setEditing] = useState(false)
  const [week, setWeek] = useState<DayRanges>(() => weekFromSlots([]))
  const [dayErrors, setDayErrors] = useState<Record<number, string>>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [changedElsewhere, setChangedElsewhere] = useState(false)

  useEffect(() => {
    let active = true
    setLoad({ status: 'loading' })
    getWeeklySchedule(specialistId)
      .then((schedule) => { if (active) setLoad({ status: 'ready', schedule }) })
      .catch((error: unknown) => { if (active) setLoad({ status: 'error', message: describeError(error).message }) })
    return () => { active = false }
  }, [specialistId, attempt, describeError])

  useEffect(() => {
    if (version === 0) return
    let active = true
    getWeeklySchedule(specialistId)
      .then((schedule) => {
        if (!active) return
        setLoad((current) => {
          if (current.status === 'ready' && !sameHours(current.schedule, schedule)) setChangedElsewhere(true)
          return { status: 'ready', schedule }
        })
      })
      // The data on screen stays; an ended session still sends the user to sign in.
      .catch((error: unknown) => { if (active) describeError(error) })
    return () => { active = false }
  }, [specialistId, version, describeError])

  // The editor closes if the profile is deactivated while it is open.
  useEffect(() => {
    if (readOnly) setEditing(false)
  }, [readOnly])

  const saved = load.status === 'ready' ? weekFromSlots(load.schedule.schedules) : weekFromSlots([])

  function startEditing() {
    setWeek(saved)
    setDayErrors({})
    setFormError(null)
    setNotice(null)
    setChangedElsewhere(false)
    setEditing(true)
  }

  function updateRange(day: number, index: number, field: 'start' | 'end', value: string) {
    setWeek((current) => ({
      ...current,
      [day]: current[day].map((range, position) => (position === index ? { ...range, [field]: value } : range)),
    }))
    setDayErrors((current) => ({ ...current, [day]: '' }))
  }

  function addRange(day: number) {
    setWeek((current) => ({ ...current, [day]: [...current[day], { ...DEFAULT_RANGE }] }))
  }

  function removeRange(day: number, index: number) {
    setWeek((current) => ({ ...current, [day]: current[day].filter((_, position) => position !== index) }))
    setDayErrors((current) => ({ ...current, [day]: '' }))
  }

  async function handleSave() {
    const invalid = validateWeek(week)
    setFormError(null)
    setDayErrors(invalid)
    if (Object.keys(invalid).length > 0) return
    setSaving(true)
    try {
      const schedule = await replaceWeeklySchedule(specialistId, slotsFromWeek(week))
      setLoad({ status: 'ready', schedule })
      setEditing(false)
      setNotice('Horario guardado correctamente.')
    } catch (error) {
      setFormError(describeError(error).message)
    } finally {
      setSaving(false)
    }
  }

  return (
    <section className="profile-section" aria-labelledby="schedule-title">
      <div className="page-header">
        <div>
          <h2 id="schedule-title">Horario semanal</h2>
          <p className="subtitle">Los días y las horas en los que atiendes. Puedes agregar varios tramos por día.</p>
        </div>
        {load.status === 'ready' && !editing && !readOnly && (
          <button type="button" className="btn btn-primary" onClick={startEditing}>Editar horario</button>
        )}
      </div>

      {load.status === 'loading' && <p role="status" className="field-hint">Cargando…</p>}

      {load.status === 'error' && (
        <div className="form-error" role="alert">
          <div>{load.message}</div>
          <div className="error-retry-action">
            <button type="button" className="btn-retry-inline" onClick={() => setAttempt(attempt + 1)}>Reintentar</button>
          </div>
        </div>
      )}

      {load.status === 'ready' && notice && <p className="notice-success" role="status">{notice}</p>}

      {load.status === 'ready' && !editing && (
        <>
          {load.schedule.schedules.length === 0 && <p className="field-hint">Aún no has definido tu horario.</p>}
          <dl className="schedule-summary">
            {DAYS.map(({ day, label }) => (
              <div key={day}>
                <dt>{label}</dt>
                <dd>{describeDay(saved[day])}</dd>
              </div>
            ))}
          </dl>
        </>
      )}

      {load.status === 'ready' && editing && !readOnly && (
        <form onSubmit={(event) => { event.preventDefault(); void handleSave() }} noValidate>
          {formError && <p className="form-error" role="alert">{formError}</p>}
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
                      onChange={(event) => updateRange(day, index, 'start', event.target.value)} />
                    <span aria-hidden="true">a</span>
                    <label className="visually-hidden" htmlFor={`end-${day}-${index}`}>{label}: hora de fin {index + 1}</label>
                    <input id={`end-${day}-${index}`} type="time" value={range.end}
                      onChange={(event) => updateRange(day, index, 'end', event.target.value)} />
                    <button type="button" className="btn btn-small" onClick={() => removeRange(day, index)}
                      aria-label={`Quitar tramo ${index + 1} de ${label}`}>Quitar</button>
                  </div>
                ))}
                {dayErrors[day] && <p className="field-error" role="alert">{label}: {dayErrors[day]}</p>}
                <button type="button" className="btn btn-small" onClick={() => addRange(day)}
                  aria-label={`Agregar tramo a ${label}`}>Agregar tramo</button>
              </fieldset>
            ))}
          </div>
          <div className="form-actions">
            <button type="submit" className="btn btn-primary" disabled={saving}>{saving ? 'Guardando...' : 'Guardar horario'}</button>
            <button type="button" className="btn btn-secondary" disabled={saving} onClick={() => setEditing(false)}>Cancelar</button>
          </div>
        </form>
      )}
    </section>
  )
}
