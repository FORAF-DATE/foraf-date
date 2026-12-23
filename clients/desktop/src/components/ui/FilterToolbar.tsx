import type { Specialty } from '../../types/catalog'
import type { ListFilters, StatusFilter } from '../../utils/listFilters'

interface FilterToolbarProps {
  filters: ListFilters
  onChange: (filters: ListFilters) => void
  searchPlaceholder: string
  specialties: Specialty[]
  showStatus?: boolean
}

/** The search box and the specialty and status selects above the catalog and specialist lists. */
export default function FilterToolbar({ filters, onChange, searchPlaceholder, specialties, showStatus = true }: FilterToolbarProps) {
  return (
    <div className="toolbar" role="search">
      <div className="toolbar-field toolbar-search">
        <label htmlFor="filter-query">Buscar</label>
        <input
          id="filter-query"
          type="search"
          placeholder={searchPlaceholder}
          value={filters.query}
          onChange={(event) => onChange({ ...filters, query: event.target.value })}
        />
      </div>
      <div className="toolbar-field">
        <label htmlFor="filter-specialty">Especialidad</label>
        <select
          id="filter-specialty"
          value={filters.specialtyId}
          onChange={(event) => onChange({ ...filters, specialtyId: event.target.value })}
        >
          <option value="">Todas</option>
          {specialties.map((specialty) => (
            <option key={specialty.id} value={specialty.id}>{specialty.name}</option>
          ))}
        </select>
      </div>
      {showStatus && (
        <div className="toolbar-field">
          <label htmlFor="filter-status">Estado</label>
          <select
            id="filter-status"
            value={filters.status}
            onChange={(event) => onChange({ ...filters, status: event.target.value as StatusFilter })}
          >
            <option value="ALL">Todos</option>
            <option value="ACTIVE">Activos</option>
            <option value="INACTIVE">Inactivos</option>
          </select>
        </div>
      )}
    </div>
  )
}
