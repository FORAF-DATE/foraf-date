import { useMemo } from 'react'
import type { Specialist } from '../types/specialist'
import { emptyListFilters, type ListFilters } from '../utils/listFilters'
import { filterSpecialists } from '../utils/specialistForm'
import { useKept } from './useKept'

export function useSpecialistFilters(specialists: Specialist[]) {
  const [filters, setFilters] = useKept<ListFilters>('filters', emptyListFilters)
  const visible = useMemo(() => filterSpecialists(specialists, filters), [specialists, filters])

  return { filters, setFilters, visible }
}
