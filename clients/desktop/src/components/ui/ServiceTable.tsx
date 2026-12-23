import { scrollIntoView } from '../../utils/dom'
import { formatPrice } from '../../utils/formatters'
import type { CatalogService } from '../../types/catalog'
import Button from './Button'
import StatusBadge from './StatusBadge'

interface ServiceTableProps {
  services: CatalogService[]
  selectedId: string | null
  /** With the detail panel open the table has less room: the fields the panel already shows are folded away. */
  compact: boolean
  canManage: boolean
  specialtyName: (id: string) => string
  onSelect: (id: string) => void
  onToggleStatus: (service: CatalogService) => void
}

export default function ServiceTable({ services, selectedId, compact, canManage, specialtyName, onSelect, onToggleStatus }: ServiceTableProps) {
  return (
    <div className="table-wrap">
      <table className="data-table">
        <caption className="visually-hidden">Servicios</caption>
        <thead>
          <tr>
            {!compact && <th scope="col" className="col-wide">Código</th>}
            <th scope="col">Servicio</th>
            {!compact && <th scope="col" className="col-narrowest">Especialidad</th>}
            {!compact && <th scope="col" className="num col-wide">Duración</th>}
            <th scope="col" className="num">Precio</th>
            {canManage && <th scope="col">Estado</th>}
            {canManage && <th scope="col"><span className="visually-hidden">Acciones</span></th>}
          </tr>
        </thead>
        <tbody>
          {services.map((service) => (
            <tr
              key={service.id}
              ref={service.id === selectedId ? scrollIntoView : undefined}
              className={service.id === selectedId ? 'row-selected' : undefined}
            >
              {!compact && <td className="mono col-wide">{service.code}</td>}
              <td>
                <Button className="link-button" onClick={() => onSelect(service.id)}>{service.name}</Button>
                {compact && <span className="cell-sub">{service.code} · {specialtyName(service.specialtyId)}</span>}
                {!compact && <span className="cell-sub cell-narrow" data-text={`${service.code} · ${service.durationMinutes} min`} />}
                {!compact && <span className="cell-sub cell-narrowest" data-text={specialtyName(service.specialtyId)} />}
              </td>
              {!compact && <td className="col-narrowest">{specialtyName(service.specialtyId)}</td>}
              {!compact && <td className="num col-wide">{service.durationMinutes} min</td>}
              <td className="num">{formatPrice(service.price)}</td>
              {canManage && (
                <td>
                  <StatusBadge active={service.active} />
                </td>
              )}
              {canManage && (
                <td className="row-actions">
                  <Button className="btn btn-small" onClick={() => onToggleStatus(service)}
                    aria-label={`${service.active ? 'Desactivar' : 'Activar'} ${service.name}`}>
                    {service.active ? 'Desactivar' : 'Activar'}
                  </Button>
                </td>
              )}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
