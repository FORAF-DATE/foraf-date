const CONTROLS = 'a[href], button, input, select, textarea, [tabindex]'

/** The elements of a dialog that Tab can reach, in order. */
function tabbableIn(panel: HTMLElement): HTMLElement[] {
  return Array.from(panel.querySelectorAll<HTMLElement>(CONTROLS))
    .filter((element) => element.tabIndex >= 0 && !element.matches(':disabled'))
}

/** Focuses the first field of the dialog, or the dialog itself when it has none. */
export function focusDialog(panel: HTMLElement) {
  const field = tabbableIn(panel).find((element) => element.matches('input, select, textarea'))
  ;(field ?? panel).focus()
}

/** Keeps a Tab press inside the dialog, wrapping around at both ends. */
export function keepTabInside(panel: HTMLElement, event: KeyboardEvent) {
  const elements = tabbableIn(panel)
  const first = elements[0]
  const last = elements[elements.length - 1]
  const active = document.activeElement
  const outside = active === panel || !panel.contains(active)
  if (first && !outside && active !== (event.shiftKey ? first : last)) return
  event.preventDefault()
  ;((event.shiftKey ? last : first) ?? panel).focus()
}
