export interface RoleDetails {
  title: string
  roleDisplay: string
}

export function getRoleDetails(role: string): RoleDetails {
  switch (role) {
    case 'ADMINISTRATOR':
      return { title: 'Administración', roleDisplay: 'Administrador' }
    case 'RECEPTIONIST':
      return { title: 'Recepción', roleDisplay: 'Recepcionista' }
    case 'OPHTHALMOLOGIST':
      return { title: 'Especialista', roleDisplay: 'Oftalmólogo' }
    default:
      return { title: 'Panel de Personal', roleDisplay: role }
  }
}
