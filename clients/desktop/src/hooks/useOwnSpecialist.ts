import { useCallback, useEffect, useRef, useState } from 'react'
import { ApiProblemError } from '../utils/errors'
import { listSpecialties } from '../services/catalogService'
import { getOwnSpecialist } from '../services/specialistService'
import type { Specialty } from '../types/catalog'
import type { Specialist } from '../types/specialist'
import { useAgendaVersion } from './useAgendaVersion'
import { useApiError } from './useApiError'

type OwnSpecialistState =
  | { status: 'loading' }
  | { status: 'ready'; profile: Specialist | null; specialties: Specialty[] }
  | { status: 'error'; message: string }

/**
 * The signed-in ophthalmologist's own profile (null while it is not registered) and the specialties to choose from.
 * It follows the live changes of the agenda, such as an administrator deactivating the profile, without losing what
 * the screen shows. `onLoaded` runs each time the profile is read from scratch (opening the screen or retrying).
 */
export function useOwnSpecialist(onLoaded?: () => void) {
  const describeError = useApiError()
  const [load, setLoad] = useState<OwnSpecialistState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const onLoadedRef = useRef(onLoaded)
  onLoadedRef.current = onLoaded
  const agendaVersion = useAgendaVersion(load.status === 'ready' ? load.profile?.id : undefined)

  useEffect(() => {
    let active = true
    setLoad({ status: 'loading' })
    // A 404 only means the profile was not registered yet.
    const own = getOwnSpecialist().catch((error: unknown) => {
      if (error instanceof ApiProblemError && error.status === 404) return null
      throw error
    })
    Promise.all([own, listSpecialties()])
      .then(([profile, specialties]) => {
        if (!active) return
        onLoadedRef.current?.()
        setLoad({ status: 'ready', profile, specialties })
      })
      .catch((error: unknown) => { if (active) setLoad({ status: 'error', message: describeError(error).message }) })
    return () => { active = false }
  }, [attempt, describeError])

  useEffect(() => {
    if (agendaVersion === 0) return
    let active = true
    getOwnSpecialist()
      .then((profile) => {
        if (active) setLoad((current) => (current.status === 'ready' ? { ...current, profile } : current))
      })
      .catch((error: unknown) => { if (active) describeError(error) })
    return () => { active = false }
  }, [agendaVersion, describeError])

  const retry = useCallback(() => setAttempt((value) => value + 1), [])
  const setProfile = useCallback((profile: Specialist) => {
    setLoad((current) => (current.status === 'ready' ? { ...current, profile } : current))
  }, [])

  return { load, agendaVersion, retry, setProfile }
}
