import { useEffect, useRef } from 'react'
import { watchAvailability } from '../services/bookingService'

/** Calls `onChange` on every live notice about free times while the screen is open. */
export function useAvailabilityNotices(onChange: () => void) {
  const onChangeRef = useRef(onChange)
  onChangeRef.current = onChange

  useEffect(() => watchAvailability(() => onChangeRef.current()), [])
}
