import { describe, expect, it } from 'vitest'
import { getNavigation } from '../src/utils/roles'

const labels = (role: string) => getNavigation(role).map((item) => item.label)

describe('Menú por rol en Electron Desktop (MEDP-FE-01)', () => {
  it('muestra al administrador los servicios, el precio, el directorio de especialistas y el personal', () => {
    expect(labels('ADMINISTRATOR')).toEqual(['Inicio', 'Gestión de citas', 'Agenda del día', 'Caja', 'Reembolsos por autorizar', 'Servicios', 'Precio de los servicios', 'Reglas de citas', 'Especialistas', 'Personal'])
  })

  it('muestra a recepción su agenda, los servicios y el precio', () => {
    expect(labels('RECEPTIONIST')).toEqual(['Inicio', 'Gestión de citas', 'Agenda del día', 'Caja', 'Servicios', 'Precio de los servicios'])
  })

  it('muestra al oftalmólogo Inicio, su agenda, las órdenes y Perfil', () => {
    expect(getNavigation('OPHTHALMOLOGIST')).toEqual([
      { to: '/panel', label: 'Inicio' },
      { to: '/agenda', label: 'Mi agenda' },
      { to: '/ordenes', label: 'Órdenes por revisar' },
      { to: '/perfil', label: 'Perfil' },
    ])
  })

  it('no ofrece secciones a un rol desconocido', () => {
    expect(labels('OTHER')).toEqual(['Inicio'])
  })
})
