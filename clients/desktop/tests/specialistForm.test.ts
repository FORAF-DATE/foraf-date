import { describe, expect, it } from 'vitest'
import type { Specialist } from '../src/types/specialist'
import {
  LICENSE_MAX_LENGTH,
  NAME_MAX_LENGTH,
  emptySpecialistFilters,
  emptySpecialistForm,
  filterSpecialists,
  formFromSpecialist,
  toSpecialistInput,
  validateSpecialistForm,
  type SpecialistFormValues,
} from '../src/pages/specialists/specialistForm'

const RETINA = 'retina-id'
const GLAUCOMA = 'glaucoma-id'

function specialist(overrides: Partial<Specialist> = {}): Specialist {
  return {
    id: 's1',
    authUserId: 'a1',
    fullName: 'Valeria Mendoza',
    professionalLicenseNumber: 'MSP-OFT-0891',
    contactEmail: 'vmendoza@foraf.org',
    status: 'ACTIVE',
    specialties: [{ id: RETINA, name: 'Retina' }],
    services: [],
    createdAt: '2026-12-12T10:00:00Z',
    updatedAt: '2026-12-12T10:00:00Z',
    ...overrides,
  }
}

function validValues(overrides: Partial<SpecialistFormValues> = {}): SpecialistFormValues {
  return { fullName: 'Diego León', professionalLicenseNumber: 'MSP-1', specialtyIds: [RETINA], serviceIds: [], ...overrides }
}

describe('Formulario del perfil del especialista (MEDP-FE-01)', () => {
  it('acepta un perfil completo', () => {
    expect(validateSpecialistForm(validValues())).toEqual({})
  })

  it('exige nombre, licencia y al menos una especialidad', () => {
    expect(validateSpecialistForm(emptySpecialistForm())).toEqual({
      fullName: 'Ingresa tu nombre completo.',
      professionalLicenseNumber: 'Ingresa tu número de licencia profesional.',
      specialtyIds: 'Elige al menos una especialidad.',
    })
    expect(validateSpecialistForm(validValues({ fullName: '  ' })).fullName).toBe('Ingresa tu nombre completo.')
  })

  it('limita la longitud del nombre y de la licencia', () => {
    expect(validateSpecialistForm(validValues({ fullName: 'N'.repeat(NAME_MAX_LENGTH) })).fullName).toBeUndefined()
    expect(validateSpecialistForm(validValues({ fullName: 'N'.repeat(NAME_MAX_LENGTH + 1) })).fullName)
      .toBe(`El nombre no puede superar ${NAME_MAX_LENGTH} caracteres.`)
    expect(validateSpecialistForm(validValues({ professionalLicenseNumber: 'L'.repeat(LICENSE_MAX_LENGTH + 1) }))
      .professionalLicenseNumber).toContain(String(LICENSE_MAX_LENGTH))
  })

  it('arma la petición sin espacios y conserva el correo ya guardado', () => {
    expect(toSpecialistInput(validValues({ fullName: '  Diego León ', professionalLicenseNumber: ' MSP-1 ' }))).toEqual({
      fullName: 'Diego León',
      professionalLicenseNumber: 'MSP-1',
      contactEmail: null,
      specialtyIds: [RETINA],
    })
    expect(toSpecialistInput(validValues(), 'a@b.org').contactEmail).toBe('a@b.org')
  })

  it('carga el formulario desde un perfil existente', () => {
    expect(formFromSpecialist(specialist({ contactEmail: null }))).toEqual({
      fullName: 'Valeria Mendoza',
      professionalLicenseNumber: 'MSP-OFT-0891',
      specialtyIds: [RETINA],
      serviceIds: [],
    })
  })
})

describe('Servicios elegidos por el especialista (MEDP-DEV-09)', () => {
  const offered = [{ id: 'offered', code: 'RET-EXAM', name: 'Examen de retina', durationMinutes: 30 }]

  it('envía solo los elegidos que ofrecen las especialidades marcadas', () => {
    const values = validValues({ serviceIds: ['offered', 'removed'] })

    expect(toSpecialistInput(values, null, offered).serviceIds).toEqual(['offered'])
  })

  it('no envía la selección mientras no conoce los servicios, para que se conserve', () => {
    expect(toSpecialistInput(validValues({ serviceIds: ['offered'] }))).not.toHaveProperty('serviceIds')
  })
})

describe('Filtros del directorio de especialistas (MEDP-FE-01)', () => {
  const list = [
    specialist(),
    specialist({ id: 's2', fullName: 'Andrés Núñez', professionalLicenseNumber: 'MSP-OFT-0100', status: 'INACTIVE',
      specialties: [{ id: GLAUCOMA, name: 'Glaucoma' }] }),
  ]

  it('devuelve todos sin filtros', () => {
    expect(filterSpecialists(list, emptySpecialistFilters)).toHaveLength(2)
  })

  it('busca por nombre sin importar tildes ni mayúsculas, y por licencia', () => {
    expect(filterSpecialists(list, { ...emptySpecialistFilters, query: 'andres nunez' }).map((s) => s.id)).toEqual(['s2'])
    expect(filterSpecialists(list, { ...emptySpecialistFilters, query: '0891' }).map((s) => s.id)).toEqual(['s1'])
  })

  it('filtra por especialidad y por estado', () => {
    expect(filterSpecialists(list, { ...emptySpecialistFilters, specialtyId: GLAUCOMA }).map((s) => s.id)).toEqual(['s2'])
    expect(filterSpecialists(list, { ...emptySpecialistFilters, status: 'ACTIVE' }).map((s) => s.id)).toEqual(['s1'])
    expect(filterSpecialists(list, { ...emptySpecialistFilters, status: 'INACTIVE', specialtyId: RETINA })).toEqual([])
  })
})
