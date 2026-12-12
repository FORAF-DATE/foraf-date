export interface NavigationItem {
  to: string
  label: string
}

/** Roles as MS-Auth reports them for staff accounts. */
export const ADMINISTRATOR_ROLE = 'ADMINISTRATOR'
export const RECEPTIONIST_ROLE = 'RECEPTIONIST'

/** Administration manages the catalog; reception reads it and keeps the standard price. */
export function canReadCatalog(role: string): boolean {
  return role === ADMINISTRATOR_ROLE || role === RECEPTIONIST_ROLE
}

/** The sections each role can open, in the order the sidebar shows them. */
export function getNavigation(role: string): NavigationItem[] {
  const items: NavigationItem[] = [{ to: '/panel', label: 'Inicio' }]
  if (canReadCatalog(role)) {
    items.push({ to: '/catalogo', label: 'Motivos de consulta' })
    items.push({ to: '/precio', label: 'Precio de la consulta' })
  }
  return items
}
