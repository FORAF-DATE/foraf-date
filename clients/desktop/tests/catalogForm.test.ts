import { describe, expect, it } from 'vitest'
import type { CatalogService } from '../src/types/catalog'
import {
  emptyFilters,
  emptyFormValues,
  filterServices,
  formValuesFromService,
  toServiceInput,
  validateServiceForm,
  type ServiceFormValues,
} from '../src/pages/catalog/catalogForm'

const RETINA = 'retina-id'
const GLAUCOMA = 'glaucoma-id'

function validValues(overrides: Partial<ServiceFormValues> = {}): ServiceFormValues {
  return {
    code: ' oct-macula ',
    name: '  Tomografía macular ',
    description: '',
    durationMinutes: '30',
    price: '45,5',
    requiresPreparation: true,
    specialtyId: RETINA,
    compatibleSpecialtyIds: [GLAUCOMA, RETINA],
    ...overrides,
  }
}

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

describe('Validación del formulario de servicios (SRVC-FE-01)', () => {
  it('acepta un formulario válido', () => {
    expect(validateServiceForm(validValues())).toEqual({})
  })

  it('pide los campos obligatorios', () => {
    expect(validateServiceForm(emptyFormValues())).toEqual({
      code: 'Ingresa el código del servicio.',
      name: 'Ingresa el nombre del servicio.',
      specialtyId: 'Selecciona la especialidad principal.',
      durationMinutes: 'Ingresa una duración entera mayor a 0 minutos.',
      price: 'Ingresa el precio del servicio.',
    })
  })

  it('trata un texto de solo espacios como vacío', () => {
    const errors = validateServiceForm(validValues({ code: '   ', name: '  ' }))
    expect(errors.code).toBe('Ingresa el código del servicio.')
    expect(errors.name).toBe('Ingresa el nombre del servicio.')
  })

  it('limita el código a 40 caracteres y el nombre a 150', () => {
    expect(validateServiceForm(validValues({ code: 'A'.repeat(40) })).code).toBeUndefined()
    expect(validateServiceForm(validValues({ code: 'A'.repeat(41) })).code).toBe('El código no puede superar 40 caracteres.')
    expect(validateServiceForm(validValues({ name: 'N'.repeat(150) })).name).toBeUndefined()
    expect(validateServiceForm(validValues({ name: 'N'.repeat(151) })).name).toBe('El nombre no puede superar 150 caracteres.')
  })

  it.each(['0', '-5', '1.5', 'abc', '', '1e3', '1234567'])('rechaza la duración %j', (duration) => {
    expect(validateServiceForm(validValues({ durationMinutes: duration })).durationMinutes)
      .toBe('Ingresa una duración entera mayor a 0 minutos.')
  })

  it('acepta duraciones enteras positivas', () => {
    expect(validateServiceForm(validValues({ durationMinutes: '1' })).durationMinutes).toBeUndefined()
    expect(validateServiceForm(validValues({ durationMinutes: ' 90 ' })).durationMinutes).toBeUndefined()
  })

  it.each(['-1', '1.234', 'abc', '100000000', '99999999.991', '1,2,3'])('rechaza el precio %j', (price) => {
    expect(validateServiceForm(validValues({ price })).price)
      .toBe('Ingresa un precio válido, de 0 a 99999999.99, con hasta 2 decimales.')
  })

  it.each(['0', '12', '12.5', '12,50', '99999999.99'])('acepta el precio %j', (price) => {
    expect(validateServiceForm(validValues({ price })).price).toBeUndefined()
  })
})

describe('Petición de servicios (SRVC-FE-01)', () => {
  it('normaliza los textos, el precio y excluye la especialidad principal de las compatibles', () => {
    expect(toServiceInput(validValues())).toEqual({
      specialtyId: RETINA,
      compatibleSpecialtyIds: [GLAUCOMA],
      code: 'OCT-MACULA',
      name: 'Tomografía macular',
      description: null,
      durationMinutes: 30,
      price: 45.5,
      requiresPreparation: true,
    })
  })

  it('conserva la descripción cuando se ingresa', () => {
    expect(toServiceInput(validValues({ description: '  Con dilatación  ' })).description).toBe('Con dilatación')
  })

  it('rellena el formulario de edición con los datos del servicio', () => {
    const values = formValuesFromService(service({
      code: 'OCT', name: 'Tomografía', description: 'Detalle', durationMinutes: 45, price: 12.5,
      requiresPreparation: true, compatibleSpecialtyIds: [GLAUCOMA],
    }))
    expect(values).toEqual({
      code: 'OCT',
      name: 'Tomografía',
      description: 'Detalle',
      durationMinutes: '45',
      price: '12.50',
      requiresPreparation: true,
      specialtyId: RETINA,
      compatibleSpecialtyIds: [GLAUCOMA],
    })
  })
})

describe('Filtros del catálogo (SRVC-FE-01)', () => {
  const services = [
    service({ id: '1', code: 'OCT', name: 'Tomografía macular', specialtyId: RETINA, active: true }),
    service({ id: '2', code: 'CV', name: 'Campo visual', specialtyId: GLAUCOMA, active: false }),
    service({ id: '3', code: 'ANGIO', name: 'Angiografía', specialtyId: RETINA, active: false }),
  ]

  it('ordena por nombre sin filtros', () => {
    expect(filterServices(services, emptyFilters).map((item) => item.name))
      .toEqual(['Angiografía', 'Campo visual', 'Tomografía macular'])
  })

  it('busca por código o nombre sin distinguir mayúsculas ni acentos', () => {
    expect(filterServices(services, { ...emptyFilters, query: 'tomografia' }).map((item) => item.id)).toEqual(['1'])
    expect(filterServices(services, { ...emptyFilters, query: 'ANGIO' }).map((item) => item.id)).toEqual(['3'])
    expect(filterServices(services, { ...emptyFilters, query: '  cv ' }).map((item) => item.id)).toEqual(['2'])
  })

  it('filtra por especialidad y por estado', () => {
    expect(filterServices(services, { ...emptyFilters, specialtyId: RETINA }).map((item) => item.id)).toEqual(['3', '1'])
    expect(filterServices(services, { ...emptyFilters, status: 'INACTIVE' }).map((item) => item.id)).toEqual(['3', '2'])
    expect(filterServices(services, { ...emptyFilters, status: 'ACTIVE' }).map((item) => item.id)).toEqual(['1'])
  })

  it('combina los filtros y devuelve vacío si nada coincide', () => {
    expect(filterServices(services, { query: 'visual', specialtyId: RETINA, status: 'ALL' })).toEqual([])
  })

  it('no modifica la lista original', () => {
    const original = [...services]
    filterServices(services, emptyFilters)
    expect(services).toEqual(original)
  })
})
