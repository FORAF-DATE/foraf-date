import type { OfferedService } from '../../types/specialist'

interface SpecialtyServiceListProps {
  services: OfferedService[]
  selectedIds: string[]
  /** Given while editing, which turns the list into checkboxes. */
  onToggle?: (serviceId: string) => void
}

export default function SpecialtyServiceList({ services, selectedIds, onToggle }: SpecialtyServiceListProps) {
  return (
    <ul className="specialty-services-list">
      {services.map((service) => (
        <li key={service.id}>
          {onToggle ? (
            <label className="check-row">
              <input type="checkbox" checked={selectedIds.includes(service.id)} onChange={() => onToggle(service.id)} />
              {service.name}
            </label>
          ) : <span>{service.name}</span>}
          <span className="field-hint">{service.durationMinutes} min</span>
        </li>
      ))}
    </ul>
  )
}
