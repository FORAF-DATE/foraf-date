import { useEffect, useState } from 'react'
import { timeInClinic } from '../utils/clinicTime'
import { useClinicHours } from './useClinicHours'

const CHECK_MS = 15000

/** Turns true when the clinic closes for the day, even with the screen already open. */
export function useClinicClosed(liveVersion: number): boolean {
  const { closing } = useClinicHours(liveVersion)
  const [now, setNow] = useState(timeInClinic)
  useEffect(() => {
    const timer = setInterval(() => setNow(timeInClinic()), CHECK_MS)
    return () => clearInterval(timer)
  }, [])
  return now >= closing
}
