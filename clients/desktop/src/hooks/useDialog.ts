import { useEffect, useRef } from 'react'

/** Moves the focus inside a dialog when it opens and closes it with Escape unless it is busy. */
export function useDialog(onClose: () => void, busy: boolean) {
  const panelRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const panel = panelRef.current
    const firstField = panel?.querySelector<HTMLElement>('input, select, textarea')
    ;(firstField ?? panel)?.focus()
  }, [])

  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape' && !busy) onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [busy, onClose])

  return panelRef
}
