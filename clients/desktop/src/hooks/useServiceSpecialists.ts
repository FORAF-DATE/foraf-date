import { useEffect, useState } from 'react'
import { listCompatibleSpecialists } from '../services/catalogService'
import type { CatalogService, CompatibleSpecialist } from '../types/catalog'
import { useAgendaVersion } from './useAgendaVersion'
import { useApiError } from './useApiError'

// The catalog drops its cached list when it receives its own event, which can arrive after the live announcement.
const CACHE_SETTLE_MS = 2000

type SpecialistsState =
  | { status: 'loading' }
  | { status: 'ready'; specialists: CompatibleSpecialist[] }
  | { status: 'error'; message: string }

/** The ophthalmologists who can attend a service, read again when the service or any specialist changes. */
export function useServiceSpecialists(service: CatalogService) {
  const describeError = useApiError()
  const [state, setState] = useState<SpecialistsState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const agendaVersion = useAgendaVersion(null, true)

  // Only another service starts from the loading message: a refresh keeps the current list on screen.
  useEffect(() => { setState({ status: 'loading' }) }, [service.id])

  useEffect(() => {
    let active = true
    const read = () => {
      listCompatibleSpecialists(service.id)
        .then((specialists) => { if (active) setState({ status: 'ready', specialists }) })
        .catch((error: unknown) => { if (active) setState({ status: 'error', message: describeError(error).message }) })
    }
    read()
    const again = agendaVersion > 0 ? setTimeout(read, CACHE_SETTLE_MS) : undefined
    return () => {
      active = false
      clearTimeout(again)
    }
  }, [service.id, service.updatedAt, attempt, agendaVersion, describeError])

  return { state, retry: () => setAttempt((value) => value + 1) }
}
