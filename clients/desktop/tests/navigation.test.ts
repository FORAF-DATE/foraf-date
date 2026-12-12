import { describe, expect, it } from 'vitest'
import { getNavigation } from '../src/utils/navigation'

const labels = (role: string) => getNavigation(role).map((item) => item.label)

describe('Menú por rol en Electron Desktop (MEDP-FE-01)', () => {
  it('muestra al administrador los motivos, el precio y el directorio de especialistas', () => {
    expect(labels('ADMINISTRATOR')).toEqual(['Inicio', 'Motivos de consulta', 'Precio de la consulta', 'Especialistas'])
  })

  it('muestra a recepción solo los motivos y el precio', () => {
    expect(labels('RECEPTIONIST')).toEqual(['Inicio', 'Motivos de consulta', 'Precio de la consulta'])
  })

  it('muestra al oftalmólogo solo Inicio y Perfil', () => {
    expect(getNavigation('OPHTHALMOLOGIST')).toEqual([
      { to: '/panel', label: 'Inicio' },
      { to: '/perfil', label: 'Perfil' },
    ])
  })

  it('no ofrece secciones a un rol desconocido', () => {
    expect(labels('OTHER')).toEqual(['Inicio'])
  })
})
