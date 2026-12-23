import { useEffect, useRef, useState } from 'react'
import { useCatalogVersion } from '../../hooks/useAgendaVersion'
import { useApiError } from '../../hooks/useApiError'
import { listSpecialtyServices } from '../../services/specialistService'
import type { OfferedService } from '../../types/specialist'

type LoadState =
  | { status: 'loading' }
  | { status: 'ready'; services: OfferedService[] }
  | { status: 'error' }

interface Props {
  specialtyIds: string[]
  /** The services the specialist chose; empty means all of them. */
  selectedIds: string[]
  /** Given while editing, which turns the list into checkboxes. */
  onToggle?: (serviceId: string) => void
  /** The services on screen, or null while they are not known. */
  onLoaded?: (services: OfferedService[] | null) => void
}

/** The services of the selected specialties, read again when that selection or the catalog changes. */
export default function SpecialtyServices({ specialtyIds, selectedIds, onToggle, onLoaded }: Props) {
  const describeError = useApiError()
  const selection = [...specialtyIds].sort().join(',')
  const [load, setLoad] = useState<LoadState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const catalogVersion = useCatalogVersion()
  const shownRequest = useRef('')
  // Every service listed for the current specialties, to notice the ones the catalog withdraws.
  const listed = useRef(new Set<string>())

  useEffect(() => {
    if (!selection) {
      shownRequest.current = ''
      onLoaded?.(null)
      return
    }
    let active = true
    // After a catalog change the list on screen stays until the new one arrives.
    const request = `${selection}:${attempt}`
    if (shownRequest.current !== request) {
      shownRequest.current = request
      listed.current.clear()
      onLoaded?.(null)
      setLoad({ status: 'loading' })
    }
    listSpecialtyServices(selection.split(','))
      .then((services) => {
        if (!active) return
        services.forEach((service) => listed.current.add(service.id))
        setLoad({ status: 'ready', services })
        onLoaded?.(services)
      })
      .catch((error: unknown) => {
        if (!active) return
        // Also signs the user out when the session expired.
        describeError(error)
        setLoad((current) => (current.status === 'ready' ? current : { status: 'error' }))
      })
    return () => { active = false }
  }, [selection, attempt, catalogVersion, describeError, onLoaded])

  // Read-only, only what the specialist attends is shown.
  const services = load.status !== 'ready' ? []
    : onToggle || selectedIds.length === 0 ? load.services
      : load.services.filter((service) => selectedIds.includes(service.id))
  const withdrawn = Boolean(onToggle) && load.status === 'ready'
    && selectedIds.some((id) => listed.current.has(id) && !load.services.some((service) => service.id === id))

  return (
    <section className="specialty-services" aria-labelledby="specialty-services-title">
      <h2 id="specialty-services-title">Servicios</h2>
      {onToggle && (
        <p className="field-hint">
          Si no marcas ninguno, atenderás todos los servicios de tu especialidad. Márcalos solo si quieres atender algunos.
        </p>
      )}
      {withdrawn && (
        <p className="form-error" role="alert">Un servicio que marcaste no está disponible temporalmente.</p>
      )}
      {!selection && <p className="field-hint">Marca una especialidad para ver sus servicios.</p>}
      {selection && load.status === 'loading' && <p className="field-hint" role="status">Cargando servicios…</p>}
      {selection && load.status === 'error' && (
        <div className="form-error" role="alert">
          <div>No se pudieron cargar los servicios. Puedes guardar tu perfil igualmente.</div>
          <div className="error-retry-action">
            <button type="button" className="btn-retry-inline" onClick={() => setAttempt(attempt + 1)}>Reintentar</button>
          </div>
        </div>
      )}
      {selection && load.status === 'ready' && services.length === 0 && (
        <p className="field-hint">
          {!onToggle && selectedIds.length > 0
            ? 'Los servicios que marcaste no están disponibles temporalmente.'
            : 'No hay servicios disponibles para estas especialidades.'}
        </p>
      )}
      {selection && services.length > 0 && (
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
      )}
    </section>
  )
}
