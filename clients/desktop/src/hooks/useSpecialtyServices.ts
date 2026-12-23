import { useEffect, useRef, useState } from 'react'
import { listSpecialtyServices } from '../services/specialistService'
import type { OfferedService } from '../types/specialist'
import { useCatalogVersion } from './useAgendaVersion'
import { useApiError } from './useApiError'

type LoadState =
  | { status: 'loading' }
  | { status: 'ready'; services: OfferedService[] }
  | { status: 'error' }

/**
 * The services of the selected specialties, read again when that selection or the catalog changes. `onLoaded` gets the
 * services on screen, or null while they are not known.
 */
export function useSpecialtyServices(specialtyIds: string[], onLoaded?: (services: OfferedService[] | null) => void) {
  const describeError = useApiError()
  const selection = [...specialtyIds].sort().join(',')
  const [load, setLoad] = useState<LoadState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const catalogVersion = useCatalogVersion()
  const shownRequest = useRef('')
  // Every service listed for the current specialties, to notice the ones the catalog withdraws.
  const listed = useRef(new Set<string>())

  useEffect(() => {
    if (!selection) {
      shownRequest.current = ''
      onLoaded?.(null)
      return
    }
    let active = true
    // After a catalog change the list on screen stays until the new one arrives.
    const request = `${selection}:${attempt}`
    if (shownRequest.current !== request) {
      shownRequest.current = request
      listed.current.clear()
      onLoaded?.(null)
      setLoad({ status: 'loading' })
    }
    listSpecialtyServices(selection.split(','))
      .then((services) => {
        if (!active) return
        services.forEach((service) => listed.current.add(service.id))
        setLoad({ status: 'ready', services })
        onLoaded?.(services)
      })
      .catch((error: unknown) => {
        if (!active) return
        // Also signs the user out when the session expired.
        describeError(error)
        setLoad((current) => (current.status === 'ready' ? current : { status: 'error' }))
      })
    return () => { active = false }
  }, [selection, attempt, catalogVersion, describeError, onLoaded])

  return {
    load,
    hasSelection: selection !== '',
    wasListed: (id: string) => listed.current.has(id),
    retry: () => setAttempt((value) => value + 1),
  }
}
