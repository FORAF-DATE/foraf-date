import { useCallback, useEffect, useState } from 'react'
import { useAgendaVersion } from '../../hooks/useAgendaVersion'
import { useApiError } from '../../hooks/useApiError'
import { listCompatibleSpecialists } from '../../services/catalogService'
import type { CatalogService, CompatibleSpecialist, Specialty } from '../../types/catalog'

// The catalog drops its cached list when it receives its own event, which can arrive after the live announcement.
const CACHE_SETTLE_MS = 2000

interface ServiceDetailPanelProps {
  service: CatalogService
  specialties: Specialty[]
  /** Administration changes the status and sees the available ophthalmologists; reception only reads. */
  canManage: boolean
  onToggleStatus: () => void
  onClose: () => void
}

type SpecialistsState =
  | { status: 'loading' }
  | { status: 'ready'; specialists: CompatibleSpecialist[] }
  | { status: 'error'; message: string }

export default function ServiceDetailPanel({ service, specialties, canManage, onToggleStatus, onClose }: ServiceDetailPanelProps) {
  const describeError = useApiError()
  const [state, setState] = useState<SpecialistsState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)

  const nameOf = useCallback(
    (id: string) => specialties.find((specialty) => specialty.id === id)?.name ?? 'Especialidad desconocida',
    [specialties],
  )

  const agendaVersion = useAgendaVersion(canManage ? null : undefined, true)

  // Only another service starts from the loading message: a refresh keeps the current list on screen.
  useEffect(() => { setState({ status: 'loading' }) }, [service.id])

  // The list is read again when the service changes and when any specialist does.
  useEffect(() => {
    if (!canManage) return undefined
    let active = true
    const read = () => {
      listCompatibleSpecialists(service.id)
        .then((specialists) => { if (active) setState({ status: 'ready', specialists }) })
        .catch((error: unknown) => { if (active) setState({ status: 'error', message: describeError(error).message }) })
    }
    read()
    const again = agendaVersion > 0 ? setTimeout(read, CACHE_SETTLE_MS) : undefined
    return () => {
      active = false
      clearTimeout(again)
    }
  }, [canManage, service.id, service.updatedAt, attempt, agendaVersion, describeError])

  return (
    <aside className="detail-panel" aria-label={`Detalle de ${service.name}`}>
      <div className="detail-header">
        <div>
          <p className="detail-eyebrow">Servicio seleccionado</p>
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
      </div>

      <dl className="detail-list">
        <div><dt>Descripción</dt><dd>{service.description ?? 'Sin descripción.'}</dd></div>
        <div>
          <dt>Especialidad principal</dt>
          <dd><span className="chip chip-primary">{nameOf(service.specialtyId)}</span></dd>
        </div>
      </dl>

      {canManage && (
      <section aria-labelledby="compatible-specialists-title">
        <h3 id="compatible-specialists-title" className="detail-subtitle">Oftalmólogos disponibles</h3>
        {state.status === 'loading' && <p role="status" className="field-hint">Cargando oftalmólogos…</p>}
        {state.status === 'error' && (
          <div className="form-error" role="alert">
            <div>{state.message}</div>
            <div className="error-retry-action">
              <button type="button" className="btn-retry-inline" onClick={() => setAttempt(attempt + 1)}>Reintentar</button>
            </div>
          </div>
        )}
        {state.status === 'ready' && (state.specialists.length === 0 ? (
          <p className="field-hint">No hay oftalmólogos disponibles.</p>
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

      {canManage && (
        <div className="detail-actions">
          <button type="button" className="btn btn-secondary" onClick={onToggleStatus}>
            {service.active ? 'Desactivar' : 'Activar'}
          </button>
        </div>
      )}
    </aside>
  )
}
