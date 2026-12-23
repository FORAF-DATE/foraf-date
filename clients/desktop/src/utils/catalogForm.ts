import type { CatalogService } from '../types/catalog'
import { fold } from './formatters'
import type { ListFilters } from './listFilters'

const PRICE_MAX = 99999999.99

function parsePrice(raw: string): number | null {
  const normalized = raw.trim().replace(',', '.')
  if (!/^\d{1,8}(\.\d{1,2})?$/.test(normalized)) return null
  const value = Number(normalized)
  return value <= PRICE_MAX ? value : null
}

/** The message for an invalid standard price, or null when it can be sent. */
export function validatePrice(raw: string): string | null {
  if (raw.trim().length === 0) return 'Ingresa el precio.'
  if (parsePrice(raw) === null) return 'Ingresa un precio válido, de 0 a 99999999.99, con hasta 2 decimales.'
  return null
}

/** The number to send once {@link validatePrice} found no error. */
export function priceFromInput(raw: string): number {
  return parsePrice(raw) ?? 0
}

/** Filters by free text (code or name, ignoring case and accents), specialty and status; sorted by name. */
export function filterServices(services: CatalogService[], filters: ListFilters): CatalogService[] {
  const query = fold(filters.query.trim())
  return services
    .filter((service) => query.length === 0 || fold(service.code).includes(query) || fold(service.name).includes(query))
    .filter((service) => filters.specialtyId.length === 0 || service.specialtyId === filters.specialtyId)
    .filter((service) => filters.status === 'ALL' || service.active === (filters.status === 'ACTIVE'))
    .sort((a, b) => a.name.localeCompare(b.name, 'es'))
}
