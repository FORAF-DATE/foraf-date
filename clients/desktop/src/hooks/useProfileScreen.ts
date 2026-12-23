import { useEffect, useState } from 'react'
import type { Specialist } from '../types/specialist'
import { useOwnSpecialist } from './useOwnSpecialist'

/** The ophthalmologist's profile screen: read-only once saved, editable on demand, locked when deactivated. */
export function useProfileScreen() {
  // A saved profile is shown read-only; the form comes back only when the user asks to edit it.
  const [editing, setEditing] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const { load, agendaVersion, retry, setProfile } = useOwnSpecialist(() => setEditing(false))
  // A deactivated profile is read-only until an administrator reactivates it.
  const deactivated = load.status === 'ready' && load.profile?.status === 'INACTIVE'

  useEffect(() => {
    if (deactivated) setEditing(false)
  }, [deactivated])

  function saved(profile: Specialist) {
    setProfile(profile)
    setEditing(false)
    setNotice('Perfil guardado correctamente.')
  }

  function startEditing() {
    setNotice(null)
    setEditing(true)
  }

  return {
    load, agendaVersion, retry, editing, deactivated, notice, saved, startEditing,
    stopEditing: () => setEditing(false),
    showForm: load.status === 'ready' && (load.profile === null || editing),
  }
}
