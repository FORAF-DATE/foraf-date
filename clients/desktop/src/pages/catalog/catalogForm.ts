import type { CatalogService, ServiceInput } from '../../types/catalog'
import type { ServiceField } from '../../utils/apiErrors'

export const CODE_MAX_LENGTH = 40
export const NAME_MAX_LENGTH = 150
export const PRICE_MAX = 99999999.99

export interface ServiceFormValues {
  code: string
  name: string
  description: string
  durationMinutes: string
  price: string
  requiresPreparation: boolean
  specialtyId: string
  compatibleSpecialtyIds: string[]
}

export type ServiceFormErrors = Partial<Record<ServiceField, string>>

export type StatusFilter = 'ALL' | 'ACTIVE' | 'INACTIVE'

export interface ServiceFilters {
  query: string
  specialtyId: string
  status: StatusFilter
}

export const emptyFilters: ServiceFilters = { query: '', specialtyId: '', status: 'ALL' }

export function emptyFormValues(): ServiceFormValues {
  return {
    code: '',
    name: '',
    description: '',
    durationMinutes: '',
    price: '',
    requiresPreparation: false,
    specialtyId: '',
    compatibleSpecialtyIds: [],
  }
}

export function formValuesFromService(service: CatalogService): ServiceFormValues {
  return {
    code: service.code,
    name: service.name,
    description: service.description ?? '',
    durationMinutes: String(service.durationMinutes),
    price: service.price.toFixed(2),
    requiresPreparation: service.requiresPreparation,
    specialtyId: service.specialtyId,
    compatibleSpecialtyIds: [...service.compatibleSpecialtyIds],
  }
}

function parsePrice(raw: string): number | null {
  const normalized = raw.trim().replace(',', '.')
  if (!/^\d{1,8}(\.\d{1,2})?$/.test(normalized)) return null
  const value = Number(normalized)
  return value <= PRICE_MAX ? value : null
}

function parseDuration(raw: string): number | null {
  const normalized = raw.trim()
  if (!/^\d{1,6}$/.test(normalized)) return null
  const value = Number(normalized)
  return value >= 1 ? value : null
}

/** Mirrors the catalog rules so most mistakes are caught before the request is sent. */
export function validateServiceForm(values: ServiceFormValues): ServiceFormErrors {
  const errors: ServiceFormErrors = {}
  const code = values.code.trim()
  const name = values.name.trim()

  if (code.length === 0) errors.code = 'Ingresa el código del servicio.'
  else if (code.length > CODE_MAX_LENGTH) errors.code = `El código no puede superar ${CODE_MAX_LENGTH} caracteres.`

  if (name.length === 0) errors.name = 'Ingresa el nombre del servicio.'
  else if (name.length > NAME_MAX_LENGTH) errors.name = `El nombre no puede superar ${NAME_MAX_LENGTH} caracteres.`

  if (values.specialtyId.length === 0) errors.specialtyId = 'Selecciona la especialidad principal.'

  if (parseDuration(values.durationMinutes) === null) {
    errors.durationMinutes = 'Ingresa una duración entera mayor a 0 minutos.'
  }

  if (values.price.trim().length === 0) errors.price = 'Ingresa el precio del servicio.'
  else if (parsePrice(values.price) === null) {
    errors.price = 'Ingresa un precio válido, de 0 a 99999999.99, con hasta 2 decimales.'
  }

  return errors
}

/** Builds the request body; call it only after {@link validateServiceForm} found no errors. */
export function toServiceInput(values: ServiceFormValues): ServiceInput {
  const description = values.description.trim()
  return {
    specialtyId: values.specialtyId,
    compatibleSpecialtyIds: values.compatibleSpecialtyIds.filter((id) => id !== values.specialtyId),
    code: values.code.trim().toUpperCase(),
    name: values.name.trim(),
    description: description.length > 0 ? description : null,
    durationMinutes: parseDuration(values.durationMinutes) ?? 0,
    price: parsePrice(values.price) ?? 0,
    requiresPreparation: values.requiresPreparation,
  }
}

function fold(text: string): string {
  return text.toLowerCase().normalize('NFD').replace(/\p{Diacritic}/gu, '')
}

/** Filters by free text (code or name, ignoring case and accents), specialty and status; sorted by name. */
export function filterServices(services: CatalogService[], filters: ServiceFilters): CatalogService[] {
  const query = fold(filters.query.trim())
  return services
    .filter((service) => query.length === 0 || fold(service.code).includes(query) || fold(service.name).includes(query))
    .filter((service) => filters.specialtyId.length === 0 || service.specialtyId === filters.specialtyId)
    .filter((service) => filters.status === 'ALL' || service.active === (filters.status === 'ACTIVE'))
    .sort((a, b) => a.name.localeCompare(b.name, 'es'))
}

const priceFormat = new Intl.NumberFormat('es-EC', { style: 'currency', currency: 'USD' })

export function formatPrice(price: number): string {
  return priceFormat.format(price)
}
