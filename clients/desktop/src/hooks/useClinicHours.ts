import { useEffect, useState } from 'react'
import { getClinicHours } from '../services/scheduleService'
import type { ClinicHours } from '../types/schedule'
import { DEFAULT_HOURS } from '../utils/scheduleForm'

/** The clinic's opening and closing time, read again whenever `liveVersion` reports a change. */
export function useClinicHours(liveVersion = 0): ClinicHours {
  const [hours, setHours] = useState(DEFAULT_HOURS)

  useEffect(() => {
    let current = true
    // If they cannot be read the usual hours are shown; the service still checks what is saved.
    getClinicHours()
      .then((read) => { if (current && read?.opening && read.closing) setHours(read) })
      .catch(() => undefined)
    return () => { current = false }
  }, [liveVersion])

  return hours
}
