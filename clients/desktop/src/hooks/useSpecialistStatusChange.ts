import { useState } from 'react'
import { changeSpecialistStatus } from '../services/specialistService'
import type { Specialist } from '../types/specialist'
import { useApiError } from './useApiError'
import { useConfirmation } from './useConfirmation'

/** Activates or deactivates a specialist after confirming. */
export function useSpecialistStatusChange(onChanged: (specialist: Specialist) => void) {
  const describeError = useApiError()
  const confirmation = useConfirmation<Specialist>()
  const [notice, setNotice] = useState<string | null>(null)

  function ask(specialist: Specialist) {
    setNotice(null)
    confirmation.open(specialist)
  }

  function confirm() {
    return confirmation.run(async (target) => {
      const wasActive = target.status === 'ACTIVE'
      onChanged(await changeSpecialistStatus(target.id, wasActive ? 'INACTIVE' : 'ACTIVE'))
      setNotice(wasActive ? 'Desactivado correctamente.' : 'Activado correctamente.')
    }, (error) => describeError(error).message)
  }

  return { notice, confirmation, ask, confirm }
}
