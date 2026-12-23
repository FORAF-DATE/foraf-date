import { useEffect, useState } from 'react'
import { getWeeklySchedule } from '../services/scheduleService'
import type { WeeklySchedule } from '../types/schedule'
import { sameHours } from '../utils/scheduleForm'
import { useApiError } from './useApiError'

type LoadState =
  | { status: 'loading' }
  | { status: 'ready'; schedule: WeeklySchedule }
  | { status: 'error'; message: string }

/** The saved weekly hours; a new `version` reads them again and tells whether they changed elsewhere. */
export function useWeeklySchedule(specialistId: string, version: number) {
  const describeError = useApiError()
  const [load, setLoad] = useState<LoadState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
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

  return {
    load,
    changedElsewhere,
    forgetChange: () => setChangedElsewhere(false),
    retry: () => setAttempt((value) => value + 1),
    saved: (schedule: WeeklySchedule) => setLoad({ status: 'ready', schedule }),
  }
}
