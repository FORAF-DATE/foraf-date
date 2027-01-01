import { useCallback, useEffect, useState } from 'react'
import { followRecords } from '../services/recordService'

/** A counter that grows with every change of a record, here or on another screen. */
export function useLiveRecords() {
  const [version, setVersion] = useState(0)
  const refresh = useCallback(() => setVersion((current) => current + 1), [])
  useEffect(() => followRecords(refresh), [refresh])
  return { version, refresh }
}
