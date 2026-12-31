import { useEffect, useRef, useState } from 'react'
/**
 * Notices that the chosen service or specialist was deactivated while being booked: it is no longer in the list.
 * `onWithdrawn` runs once; the notice stays until `dismiss`.
 */
export function useWithdrawn(chosen: { id: string } | null, offered: { id: string }[] | null,
  onWithdrawn: () => void) {
  const [withdrawn, setWithdrawn] = useState(false)
  const onWithdrawnRef = useRef(onWithdrawn)
  onWithdrawnRef.current = onWithdrawn
  const missing = Boolean(chosen && offered && !offered.some((item) => item.id === chosen.id))

  useEffect(() => {
    if (!missing) return
    setWithdrawn(true)
    onWithdrawnRef.current()
  }, [missing])

  return { withdrawn, dismiss: () => setWithdrawn(false) }
}
