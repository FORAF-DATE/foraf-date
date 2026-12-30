import { useMemo } from 'react'
import type { CatalogService } from '../types/catalog'
import { filterServices } from '../utils/catalogForm'
import { emptyListFilters, type ListFilters } from '../utils/listFilters'
import { useKept } from './useKept'

/** What the list of services shows: the filters and the selected service. */
export function useServiceBrowser(services: CatalogService[]) {
  const [filters, setFilters] = useKept<ListFilters>('filters', emptyListFilters)
  const [selectedId, setSelectedId] = useKept<string | null>('service', null)
  const visible = useMemo(() => filterServices(services, filters), [services, filters])
  const selected = services.find((service) => service.id === selectedId) ?? null

  return { filters, setFilters, visible, selected, selectedId, setSelectedId }
}
