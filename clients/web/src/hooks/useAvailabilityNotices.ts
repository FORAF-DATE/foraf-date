import { useEffect, useRef } from 'react'
import { watchAvailability, watchServices } from '../services/bookingService'
import { watchRecords } from '../services/recordService'

/** Calls `onChange` on every live notice about free times while the screen is open. */
export function useAvailabilityNotices(onChange: () => void) {
  useNotices(watchAvailability, onChange)
}

/** The same for the list of services. */
export function useServiceNotices(onChange: () => void) {
  useNotices(watchServices, onChange)
}

/** The same for the patient's clinical records. */
export function useRecordNotices(onChange: () => void) {
  useNotices(watchRecords, onChange)
}

function useNotices(watch: (onChange: () => void) => () => void, onChange: () => void) {
  const onChangeRef = useRef(onChange)
  onChangeRef.current = onChange

  useEffect(() => watch(() => onChangeRef.current()), [watch])
}
