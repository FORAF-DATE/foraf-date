import type { CatalogService, CompatibleSpecialist, Specialty, StandardPrice } from '../types/catalog'
import { apiRequest } from './apiClient'

export function listServices(): Promise<CatalogService[]> {
  return apiRequest<CatalogService[]>({ service: 'catalog', method: 'GET', path: 'services' })
}

export function listSpecialties(): Promise<Specialty[]> {
  return apiRequest<Specialty[]>({ service: 'catalog', method: 'GET', path: 'specialties' })
}

export function changeServiceStatus(id: string, active: boolean): Promise<CatalogService> {
  return apiRequest<CatalogService>({
    service: 'catalog',
    method: 'PATCH',
    path: `services/${id}/status`,
    body: { active },
  })
}

export function listCompatibleSpecialists(serviceId: string): Promise<CompatibleSpecialist[]> {
  return apiRequest<CompatibleSpecialist[]>({
    service: 'catalog',
    method: 'GET',
    path: `services/${serviceId}/specialists`,
  })
}

export function getStandardPrice(): Promise<StandardPrice> {
  return apiRequest<StandardPrice>({ service: 'catalog', method: 'GET', path: 'catalog/price' })
}

export function changeStandardPrice(price: number): Promise<StandardPrice> {
  return apiRequest<StandardPrice>({ service: 'catalog', method: 'PUT', path: 'catalog/price', body: { price } })
}
