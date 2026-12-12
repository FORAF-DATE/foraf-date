import { useCallback, useEffect, useState } from 'react'
import { useApiError } from '../../hooks/useApiError'
import { listCompatibleSpecialists } from '../../services/catalogApi'
import type { CatalogService, CompatibleSpecialist, Specialty } from '../../types/catalog'
import { formatPrice } from './catalogForm'

interface ServiceDetailPanelProps {
  service: CatalogService
  specialties: Specialty[]
  /** Administration changes the status and sees the compatible specialists; reception only reads and prints. */
  canManage: boolean
  onPrint: () => void
  onToggleStatus: () => void
  onClose: () => void
}

type SpecialistsState =
  | { status: 'loading' }
  | { status: 'ready'; specialists: CompatibleSpecialist[] }
  | { status: 'error'; message: string }

export default function ServiceDetailPanel({ service, specialties, canManage, onPrint, onToggleStatus, onClose }: ServiceDetailPanelProps) {
  const describeError = useApiError()
  const [state, setState] = useState<SpecialistsState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)

  const nameOf = useCallback(
    (id: string) => specialties.find((specialty) => specialty.id === id)?.name ?? 'Especialidad desconocida',
    [specialties],
  )

  // The list depends on the specialties of the service, so it is read again whenever the service changes.
  useEffect(() => {
    if (!canManage) return undefined
    let active = true
    setState({ status: 'loading' })
    listCompatibleSpecialists(service.id)
      .then((specialists) => { if (active) setState({ status: 'ready', specialists }) })
      .catch((error: unknown) => { if (active) setState({ status: 'error', message: describeError(error).message }) })
    return () => { active = false }
  }, [canManage, service.id, service.updatedAt, attempt, describeError])

  return (
    <aside className="detail-panel" aria-label={`Detalle de ${service.name}`}>
      <p className="print-only print-brand">FORAF-DATE · Motivos de consulta · {new Date().toLocaleDateString('es-EC')}</p>
      <div className="detail-header">
        <div>
          <p className="detail-eyebrow">Motivo seleccionado</p>
          <h2 className="detail-title">{service.name}</h2>
          <p className="detail-code">{service.code}</p>
        </div>
        <button type="button" className="btn btn-ghost" onClick={onClose} aria-label="Cerrar detalle">Cerrar</button>
      </div>

      <span className={service.active ? 'badge badge-active' : 'badge badge-inactive'}>
        {service.active ? 'Activo' : 'Inactivo'}
      </span>

      <div className="detail-stats">
        <div className="detail-stat">
          <span className="detail-stat-label">Duración</span>
          <span className="detail-stat-value">{service.durationMinutes} min</span>
        </div>
        <div className="detail-stat">
          <span className="detail-stat-label">Precio</span>
          <span className="detail-stat-value">{formatPrice(service.price)}</span>
        </div>
      </div>

      <dl className="detail-list">
        <div><dt>Descripción</dt><dd>{service.description ?? 'Sin descripción.'}</dd></div>
        <div>
          <dt>Especialidad principal</dt>
          <dd><span className="chip chip-primary">{nameOf(service.specialtyId)}</span></dd>
        </div>
        <div>
          <dt>Especialidades compatibles</dt>
          <dd>
            {service.compatibleSpecialtyIds.length > 0
              ? <span className="chip-list">{service.compatibleSpecialtyIds.map((id) => <span key={id} className="chip">{nameOf(id)}</span>)}</span>
              : 'Ninguna.'}
          </dd>
        </div>
        <div><dt>Preparación previa</dt><dd>{service.requiresPreparation ? 'Sí' : 'No'}</dd></div>
      </dl>

      {canManage && (
      <section aria-labelledby="compatible-specialists-title">
        <h3 id="compatible-specialists-title" className="detail-subtitle">Especialistas compatibles</h3>
        {state.status === 'loading' && <p role="status" className="field-hint">Cargando especialistas…</p>}
        {state.status === 'error' && (
          <div className="form-error" role="alert">
            <div>{state.message}</div>
            <div className="error-retry-action">
              <button type="button" className="btn-retry-inline" onClick={() => setAttempt(attempt + 1)}>Reintentar</button>
            </div>
          </div>
        )}
        {state.status === 'ready' && (state.specialists.length === 0 ? (
          <p className="field-hint">No hay especialistas activos disponibles.</p>
        ) : (
          <ul className="specialist-list">
            {state.specialists.map((specialist) => (
              <li key={specialist.id}>
                <span className="specialist-name">{specialist.fullName}</span>
                <span className="specialist-specialties">{specialist.specialtyIds.map(nameOf).join(', ')}</span>
              </li>
            ))}
          </ul>
        ))}
      </section>
      )}

      <div className="detail-actions">
        <button type="button" className="btn btn-secondary" onClick={onPrint}>Imprimir</button>
        {canManage && (
          <button type="button" className="btn btn-secondary" onClick={onToggleStatus}>
            {service.active ? 'Desactivar' : 'Activar'}
          </button>
        )}
      </div>
    </aside>
  )
}
