import { useEffect, useState } from 'react'
import { timeInClinic } from '../utils/clinicTime'
import { CLOSING } from '../utils/scheduleForm'

const CHECK_MS = 15000
const isClosed = () => timeInClinic() >= CLOSING

/** Turns true when the clinic closes for the day, even with the screen already open. */
export function useClinicClosed(): boolean {
  const [closed, setClosed] = useState(isClosed)
  useEffect(() => {
    const timer = setInterval(() => setClosed(isClosed()), CHECK_MS)
    return () => clearInterval(timer)
  }, [])
  return closed
}
