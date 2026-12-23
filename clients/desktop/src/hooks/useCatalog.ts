import { useCallback, useMemo } from 'react'
import { listServices, listSpecialties } from '../services/catalogService'
import type { CatalogService } from '../types/catalog'
import { useCatalogVersion } from './useAgendaVersion'
import { useRemoteData } from './useRemoteData'

/** The services of the catalog and their specialties, read again when they change on another screen. */
export function useCatalog() {
  const catalogVersion = useCatalogVersion()
  // A service changed on another screen: read again without hiding the list or touching the filters.
  const { state, reload, update } = useRemoteData(
    async () => {
      const [services, specialties] = await Promise.all([listServices(), listSpecialties()])
      return { services, specialties }
    },
    '',
    catalogVersion,
  )

  const services = state.status === 'ready' ? state.data.services : []
  const specialties = useMemo(() => (state.status === 'ready' ? state.data.specialties : []), [state])
  const specialtyName = useCallback(
    (id: string) => specialties.find((specialty) => specialty.id === id)?.name ?? 'Especialidad desconocida',
    [specialties],
  )

  function replaceService(updated: CatalogService) {
    update((data) => ({
      ...data,
      services: data.services.map((service) => (service.id === updated.id ? updated : service)),
    }))
  }

  return { state, reload, services, specialties, specialtyName, replaceService }
}
