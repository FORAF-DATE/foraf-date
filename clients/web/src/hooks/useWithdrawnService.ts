import { useEffect, useRef, useState } from 'react'
import type { CatalogService } from '../types/booking'

/**
 * Notices that the chosen service was deactivated while it was being booked: it is no longer in the list.
 * `onWithdrawn` runs once; the notice stays until `dismiss`.
 */
export function useWithdrawnService(chosen: CatalogService | null, offered: CatalogService[] | null,
  onWithdrawn: () => void) {
  const [withdrawn, setWithdrawn] = useState(false)
  const onWithdrawnRef = useRef(onWithdrawn)
  onWithdrawnRef.current = onWithdrawn
  const missing = Boolean(chosen && offered && !offered.some((service) => service.id === chosen.id))

  useEffect(() => {
    if (!missing) return
    setWithdrawn(true)
    onWithdrawnRef.current()
  }, [missing])

  return { withdrawn, dismiss: () => setWithdrawn(false) }
}
