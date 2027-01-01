import { PATHS } from '../config/paths'

interface NavigationItem {
  to: string
  label: string
}

interface RoleDetails {
  title: string
  roleDisplay: string
}

/** Roles as MS-Auth reports them for staff accounts. */
const ADMINISTRATOR_ROLE = 'ADMINISTRATOR'
const RECEPTIONIST_ROLE = 'RECEPTIONIST'
const OPHTHALMOLOGIST_ROLE = 'OPHTHALMOLOGIST'

/** Every staff role, in the order the sign-in guide shows them. */
export const STAFF_ROLES = [ADMINISTRATOR_ROLE, RECEPTIONIST_ROLE, OPHTHALMOLOGIST_ROLE] as const

export function getRoleDetails(role: string): RoleDetails {
  switch (role) {
    case ADMINISTRATOR_ROLE:
      return { title: 'Administración', roleDisplay: 'Administrador' }
    case RECEPTIONIST_ROLE:
      return { title: 'Recepción', roleDisplay: 'Recepcionista' }
    case OPHTHALMOLOGIST_ROLE:
      return { title: 'Especialista', roleDisplay: 'Oftalmólogo' }
    default:
      return { title: 'Panel de Personal', roleDisplay: role }
  }
}

export const isAdministrator = (role: string) => role === ADMINISTRATOR_ROLE

export const isReceptionist = (role: string) => role === RECEPTIONIST_ROLE

export const isOphthalmologist = (role: string) => role === OPHTHALMOLOGIST_ROLE

/** Administration manages the catalog; reception reads it and keeps the standard price. */
export function canReadCatalog(role: string): boolean {
  return role === ADMINISTRATOR_ROLE || role === RECEPTIONIST_ROLE
}

/** The board is for every staff role; a specialist only gets their own appointments. */
export const canSeeAgenda = (role: string) => (STAFF_ROLES as readonly string[]).includes(role)

/** Reception books and checks in; administration authorizes changes past the patient's deadline. */
export const canManageAppointments = (role: string) => isReceptionist(role) || isAdministrator(role)

/** Cash is handled at reception and by administration. */
export const canUseCashDesk = (role: string) => isReceptionist(role) || isAdministrator(role)

/** The sections each role can open, in the order the sidebar shows them. */
export function getNavigation(role: string): NavigationItem[] {
  const items: NavigationItem[] = [{ to: PATHS.panel, label: 'Inicio' }]
  if (canManageAppointments(role)) items.push({ to: PATHS.management, label: 'Gestión de citas' })
  if (canSeeAgenda(role)) items.push({ to: PATHS.agenda, label: isOphthalmologist(role) ? 'Mi agenda' : 'Agenda del día' })
  if (canUseCashDesk(role)) items.push({ to: PATHS.cashDesk, label: 'Caja' })
  if (isAdministrator(role)) items.push({ to: PATHS.authorizations, label: 'Reembolsos por autorizar' })
  if (canReadCatalog(role)) {
    items.push({ to: PATHS.catalog, label: 'Servicios' })
    items.push({ to: PATHS.price, label: 'Precio de los servicios' })
  }
  if (isAdministrator(role)) {
    items.push({ to: PATHS.rules, label: 'Reglas de citas' })
    items.push({ to: PATHS.specialists, label: 'Especialistas' })
    items.push({ to: PATHS.staffAccounts, label: 'Personal' })
  }
  if (isOphthalmologist(role)) {
    items.push({ to: PATHS.orders, label: 'Órdenes por revisar' })
    items.push({ to: PATHS.profile, label: 'Perfil' })
  }
  return items
}
