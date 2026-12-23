import type { ReactNode } from 'react'
import type { CatalogService } from '../../types/catalog'
import Button from './Button'
import StatusBadge from './StatusBadge'

interface ServiceDetailPanelProps {
  service: CatalogService
  specialtyName: (id: string) => string
  /** Administration changes the status; reception only reads. */
  canManage: boolean
  /** The available ophthalmologists, shown to administration. */
  specialists: ReactNode
  onToggleStatus: () => void
  onClose: () => void
}

export default function ServiceDetailPanel({ service, specialtyName, canManage, specialists, onToggleStatus, onClose }: ServiceDetailPanelProps) {
  return (
    <aside className="detail-panel" aria-label={`Detalle de ${service.name}`}>
      <div className="detail-header">
        <div>
          <p className="detail-eyebrow">Servicio seleccionado</p>
          <h2 className="detail-title">{service.name}</h2>
          <p className="detail-code">{service.code}</p>
        </div>
        <Button className="btn btn-ghost" onClick={onClose} aria-label="Cerrar detalle">Cerrar</Button>
      </div>

      <StatusBadge active={service.active} />

      <div className="detail-stats">
        <div className="detail-stat">
          <span className="detail-stat-label">Duración</span>
          <span className="detail-stat-value">{service.durationMinutes} min</span>
        </div>
      </div>

      <dl className="detail-list">
        <div><dt>Descripción</dt><dd>{service.description ?? 'Sin descripción.'}</dd></div>
        <div>
          <dt>Especialidad principal</dt>
          <dd><span className="chip chip-primary">{specialtyName(service.specialtyId)}</span></dd>
        </div>
      </dl>

      {specialists}

      {canManage && (
        <div className="detail-actions">
          <Button className="btn btn-secondary" onClick={onToggleStatus}>
            {service.active ? 'Desactivar' : 'Activar'}
          </Button>
        </div>
      )}
    </aside>
  )
}
