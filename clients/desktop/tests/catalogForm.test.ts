import { describe, expect, it } from 'vitest'
import type { CatalogService } from '../src/types/catalog'
import {
  filterServices,
  priceFromInput,
  validatePrice,
} from '../src/utils/catalogForm'
import { emptyListFilters } from '../src/utils/listFilters'

const RETINA = 'retina-id'
const GLAUCOMA = 'glaucoma-id'

function service(overrides: Partial<CatalogService>): CatalogService {
  return {
    id: 'id',
    specialtyId: RETINA,
    compatibleSpecialtyIds: [],
    code: 'CODE',
    name: 'Servicio',
    description: null,
    durationMinutes: 30,
    price: 10,
    requiresPreparation: false,
    active: true,
    createdAt: '2026-12-01T10:00:00Z',
    updatedAt: '2026-12-01T10:00:00Z',
    ...overrides,
  }
}

describe('Validación del precio estándar (SRVC-FE-01)', () => {
  it.each(['-1', '1.234', 'abc', '100000000', '99999999.991', '1,2,3'])('rechaza el precio %j', (price) => {
    expect(validatePrice(price)).toBe('Ingresa un precio válido, de 0 a 99999999.99, con hasta 2 decimales.')
  })

  it('pide el precio cuando está vacío', () => {
    expect(validatePrice('')).toBe('Ingresa el precio.')
    expect(validatePrice('   ')).toBe('Ingresa el precio.')
  })

  it.each(['0', '12', '12.5', '12,50', '99999999.99'])('acepta el precio %j', (price) => {
    expect(validatePrice(price)).toBeNull()
  })

  it('convierte el texto en un número', () => {
    expect(priceFromInput('12,50')).toBe(12.5)
    expect(priceFromInput(' 7 ')).toBe(7)
  })
})

describe('Filtros del catálogo (SRVC-FE-01)', () => {
  const services = [
    service({ id: '1', code: 'OCT', name: 'Tomografía macular', specialtyId: RETINA, active: true }),
    service({ id: '2', code: 'CV', name: 'Campo visual', specialtyId: GLAUCOMA, active: false }),
    service({ id: '3', code: 'ANGIO', name: 'Angiografía', specialtyId: RETINA, active: false }),
  ]

  it('ordena por nombre sin filtros', () => {
    expect(filterServices(services, emptyListFilters).map((item) => item.name))
      .toEqual(['Angiografía', 'Campo visual', 'Tomografía macular'])
  })

  it('busca por código o nombre sin distinguir mayúsculas ni acentos', () => {
    expect(filterServices(services, { ...emptyListFilters, query: 'tomografia' }).map((item) => item.id)).toEqual(['1'])
    expect(filterServices(services, { ...emptyListFilters, query: 'ANGIO' }).map((item) => item.id)).toEqual(['3'])
    expect(filterServices(services, { ...emptyListFilters, query: '  cv ' }).map((item) => item.id)).toEqual(['2'])
  })

  it('filtra por especialidad y por estado', () => {
    expect(filterServices(services, { ...emptyListFilters, specialtyId: RETINA }).map((item) => item.id)).toEqual(['3', '1'])
    expect(filterServices(services, { ...emptyListFilters, status: 'INACTIVE' }).map((item) => item.id)).toEqual(['3', '2'])
    expect(filterServices(services, { ...emptyListFilters, status: 'ACTIVE' }).map((item) => item.id)).toEqual(['1'])
  })

  it('combina los filtros y devuelve vacío si nada coincide', () => {
    expect(filterServices(services, { query: 'visual', specialtyId: RETINA, status: 'ALL' })).toEqual([])
  })

  it('no modifica la lista original', () => {
    const original = [...services]
    filterServices(services, emptyListFilters)
    expect(services).toEqual(original)
  })
})
