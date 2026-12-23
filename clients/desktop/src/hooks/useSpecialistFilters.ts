import { useMemo, useState } from 'react'
import type { Specialist } from '../types/specialist'
import { emptyListFilters, type ListFilters } from '../utils/listFilters'
import { filterSpecialists } from '../utils/specialistForm'

export function useSpecialistFilters(specialists: Specialist[]) {
  const [filters, setFilters] = useState<ListFilters>(emptyListFilters)
  const visible = useMemo(() => filterSpecialists(specialists, filters), [specialists, filters])

  return { filters, setFilters, visible }
}
