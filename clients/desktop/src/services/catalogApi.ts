import type { CatalogService, CompatibleSpecialist, ServiceInput, Specialty } from '../types/catalog'
import { apiRequest } from './apiClient'

export function listServices(): Promise<CatalogService[]> {
  return apiRequest<CatalogService[]>({ service: 'catalog', method: 'GET', path: 'services' })
}

export function listSpecialties(): Promise<Specialty[]> {
  return apiRequest<Specialty[]>({ service: 'catalog', method: 'GET', path: 'specialties' })
}

export function createService(input: ServiceInput): Promise<CatalogService> {
  return apiRequest<CatalogService>({ service: 'catalog', method: 'POST', path: 'services', body: input })
}

export function updateService(id: string, input: ServiceInput): Promise<CatalogService> {
  return apiRequest<CatalogService>({ service: 'catalog', method: 'PUT', path: `services/${id}`, body: input })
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
