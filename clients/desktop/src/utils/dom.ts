/** Brings an element into view, for example a row that landed far from the top after saving. */
export function scrollIntoView(element: HTMLElement | null) {
  if (element && typeof element.scrollIntoView === 'function') element.scrollIntoView({ block: 'nearest' })
}
