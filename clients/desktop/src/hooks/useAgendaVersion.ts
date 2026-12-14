import { useEffect, useState } from 'react'
import { PRICE_STREAM } from '../../electron/agendaStream'
import { followAgenda } from '../services/agendaStream'

/**
 * A counter that grows each time the live stream reports a change of the specialist (`null`: of any specialist).
 * With `undefined` nothing is followed. With `refreshOnConnect` it also grows once the stream is first connected.
 */
export function useAgendaVersion(specialistId: string | null | undefined, refreshOnConnect = false): number {
  const [version, setVersion] = useState(0)
  useEffect(() => {
    if (specialistId === undefined) return
    return followAgenda(specialistId, () => setVersion((current) => current + 1), refreshOnConnect)
  }, [specialistId, refreshOnConnect])
  return version
}

/** Grows each time a service or the price changes in the catalog. */
export function useCatalogVersion(): number {
  return useAgendaVersion(PRICE_STREAM, true)
}
