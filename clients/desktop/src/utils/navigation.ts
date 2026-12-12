export interface NavigationItem {
  to: string
  label: string
}

/** Roles as MS-Auth reports them for staff accounts. */
export const ADMINISTRATOR_ROLE = 'ADMINISTRATOR'

/** The sections each role can open, in the order the sidebar shows them. */
export function getNavigation(role: string): NavigationItem[] {
  const items: NavigationItem[] = [{ to: '/panel', label: 'Inicio' }]
  if (role === ADMINISTRATOR_ROLE) {
    items.push({ to: '/catalogo', label: 'Catálogo de servicios' })
  }
  return items
}
