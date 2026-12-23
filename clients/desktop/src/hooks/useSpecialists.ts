import { listSpecialties } from '../services/catalogService'
import { listSpecialists } from '../services/specialistService'
import type { Specialist } from '../types/specialist'
import { useAgendaVersion, useCatalogVersion } from './useAgendaVersion'
import { useRemoteData } from './useRemoteData'

/** The specialist profiles and the specialties, read again when they change on another screen. */
export function useSpecialists() {
  const version = useAgendaVersion(null)
  // The names of the Servicios column come from the catalog.
  const catalogVersion = useCatalogVersion()
  // A new version means a specialist or a service changed somewhere: reload without hiding the list or the filters.
  const { state, reload, update } = useRemoteData(
    async () => {
      const [specialists, specialties] = await Promise.all([listSpecialists(), listSpecialties()])
      return { specialists, specialties }
    },
    '',
    version + catalogVersion,
  )

  const specialists = state.status === 'ready' ? state.data.specialists : []
  const specialties = state.status === 'ready' ? state.data.specialties : []

  function replaceSpecialist(updated: Specialist) {
    update((data) => ({
      ...data,
      specialists: data.specialists.map((specialist) => (specialist.id === updated.id ? updated : specialist)),
    }))
  }

  return { state, reload, specialists, specialties, replaceSpecialist }
}
