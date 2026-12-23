export type StatusFilter = 'ALL' | 'ACTIVE' | 'INACTIVE'

/** What the search box and the two selects of the catalog and specialist lists narrow down. */
export interface ListFilters {
  query: string
  specialtyId: string
  status: StatusFilter
}

export const emptyListFilters: ListFilters = { query: '', specialtyId: '', status: 'ALL' }

export function hasActiveFilters(filters: ListFilters): boolean {
  return filters.query.trim() !== '' || filters.specialtyId !== '' || filters.status !== 'ALL'
}

/** The list without the value when it was there, or with it when it was not. */
export function toggled(values: string[], value: string): string[] {
  return values.includes(value) ? values.filter((current) => current !== value) : [...values, value]
}
