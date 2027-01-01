import { useEffect, useState, type FormEvent } from 'react'
import { replaceWeeklySchedule } from '../services/scheduleService'
import type { WeeklySchedule } from '../types/schedule'
import { slotsFromWeek, weekFromSlots, workingDay, type DayRanges } from '../utils/scheduleForm'
import { useApiError } from './useApiError'
import { useClinicHours } from './useClinicHours'

/** The edition of the weekly hours, saved as a whole; it closes if the profile is deactivated meanwhile. */
export function useScheduleEditor(specialistId: string, readOnly: boolean, onSaved: (schedule: WeeklySchedule) => void,
  liveVersion: number) {
  const describeError = useApiError()
  const hours = useClinicHours(liveVersion)
  const [editing, setEditing] = useState(false)
  const [week, setWeek] = useState<DayRanges>(() => weekFromSlots([]))
  const [formError, setFormError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    if (readOnly) setEditing(false)
  }, [readOnly])

  function start(saved: DayRanges) {
    setWeek(saved)
    setFormError(null)
    setNotice(null)
    setEditing(true)
  }

  function toggleDay(day: number) {
    setWeek((current) => ({ ...current, [day]: current[day].length > 0 ? [] : [workingDay(hours)] }))
  }

  async function save(event: FormEvent) {
    event.preventDefault()
    setFormError(null)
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

  return { hours, editing, week, formError, notice, saving, start, cancel: () => setEditing(false), toggleDay, save }
}
