import { useEffect, useRef } from 'react'

/** Focuses the first input of a dialog when it opens and gives the focus back when it closes. */
export function useDialogFocus() {
  const dialogRef = useRef<HTMLElement>(null)

  useEffect(() => {
    const previousFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null
    dialogRef.current?.querySelector<HTMLElement>('input')?.focus()
    return () => {
      if (previousFocus?.isConnected) previousFocus.focus()
    }
  }, [])

  return dialogRef
}
