import { useEffect, useState } from 'react'
import { followAgenda } from '../services/agendaStream'

/**
 * A counter that grows each time the live stream reports a change of the specialist (`null`: of any specialist).
 * With `undefined` nothing is followed.
 */
export function useAgendaVersion(specialistId: string | null | undefined): number {
  const [version, setVersion] = useState(0)
  useEffect(() => {
    if (specialistId === undefined) return
    return followAgenda(specialistId, () => setVersion((current) => current + 1))
  }, [specialistId])
  return version
}
