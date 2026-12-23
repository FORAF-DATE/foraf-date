import { useState } from 'react'
import { changeServiceStatus } from '../services/catalogService'
import type { CatalogService } from '../types/catalog'
import { useApiError } from './useApiError'
import { useConfirmation } from './useConfirmation'

/** Activates or deactivates a service after confirming. */
export function useServiceStatusChange(onChanged: (service: CatalogService) => void) {
  const describeError = useApiError()
  const confirmation = useConfirmation<CatalogService>()
  const [notice, setNotice] = useState<string | null>(null)

  function ask(service: CatalogService) {
    setNotice(null)
    confirmation.open(service)
  }

  function confirm() {
    return confirmation.run(async (target) => {
      onChanged(await changeServiceStatus(target.id, !target.active))
      setNotice(target.active ? 'Desactivado correctamente.' : 'Activado correctamente.')
    }, (error) => describeError(error).message)
  }

  return { notice, confirmation, ask, confirm }
}
