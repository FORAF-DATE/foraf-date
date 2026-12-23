import { useEffect, useRef } from 'react'
import { focusDialog, keepTabInside } from '../utils/dialogFocus'

/**
 * Keyboard behavior of a modal dialog: the focus moves inside and stays there, Escape closes it unless it is busy,
 * and closing it gives the focus back to the element that opened it.
 */
export function useDialog<T extends HTMLElement>(onClose: () => void, busy: boolean) {
  const panelRef = useRef<T>(null)

  useEffect(() => {
    const opener = document.activeElement instanceof HTMLElement ? document.activeElement : null
    if (panelRef.current) focusDialog(panelRef.current)
    return () => {
      if (opener?.isConnected) opener.focus()
    }
  }, [])

  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape' && !busy) onClose()
      if (event.key === 'Tab' && panelRef.current) keepTabInside(panelRef.current, event)
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [busy, onClose])

  return panelRef
}
