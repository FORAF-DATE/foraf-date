import { useEffect, useState, type FormEvent } from 'react'
import { replaceWeeklySchedule } from '../services/scheduleService'
import type { WeeklySchedule } from '../types/schedule'
import { DEFAULT_RANGE, slotsFromWeek, validateWeek, weekFromSlots, type DayRanges } from '../utils/scheduleForm'
import { useApiError } from './useApiError'

/** The edition of the weekly hours, saved as a whole; it closes if the profile is deactivated meanwhile. */
export function useScheduleEditor(specialistId: string, readOnly: boolean, onSaved: (schedule: WeeklySchedule) => void) {
  const describeError = useApiError()
  const [editing, setEditing] = useState(false)
  const [week, setWeek] = useState<DayRanges>(() => weekFromSlots([]))
  const [dayErrors, setDayErrors] = useState<Record<number, string>>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    if (readOnly) setEditing(false)
  }, [readOnly])

  function start(saved: DayRanges) {
    setWeek(saved)
    setDayErrors({})
    setFormError(null)
    setNotice(null)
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

  async function save(event: FormEvent) {
    event.preventDefault()
    const invalid = validateWeek(week)
    setFormError(null)
    setDayErrors(invalid)
    if (Object.keys(invalid).length > 0) return
    setSaving(true)
    try {
      onSaved(await replaceWeeklySchedule(specialistId, slotsFromWeek(week)))
      setEditing(false)
      setNotice('Horario guardado correctamente.')
    } catch (error) {
      setFormError(describeError(error).message)
    } finally {
      setSaving(false)
    }
  }

  return { editing, week, dayErrors, formError, notice, saving, start, cancel: () => setEditing(false), updateRange, addRange, removeRange, save }
}
