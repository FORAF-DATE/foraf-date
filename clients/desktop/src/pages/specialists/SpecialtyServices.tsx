import { useEffect, useState } from 'react'
import { useApiError } from '../../hooks/useApiError'
import { listSpecialtyServices } from '../../services/specialistApi'
import type { OfferedService } from '../../types/specialist'

type LoadState =
  | { status: 'loading' }
  | { status: 'ready'; services: OfferedService[] }
  | { status: 'error' }

/** The services covered by the selected specialties, read again every time the selection changes. Read-only. */
export default function SpecialtyServices({ specialtyIds }: { specialtyIds: string[] }) {
  const describeError = useApiError()
  const selection = [...specialtyIds].sort().join(',')
  const [load, setLoad] = useState<LoadState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    if (!selection) return
    let active = true
    setLoad({ status: 'loading' })
    listSpecialtyServices(selection.split(','))
      .then((services) => { if (active) setLoad({ status: 'ready', services }) })
      .catch((error: unknown) => {
        if (!active) return
        // Also signs the user out when the session expired.
        describeError(error)
        setLoad({ status: 'error' })
      })
    return () => { active = false }
  }, [selection, attempt, describeError])

  return (
    <section className="specialty-services" aria-labelledby="specialty-services-title">
      <h2 id="specialty-services-title">Servicios</h2>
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
      {selection && load.status === 'ready' && load.services.length === 0 && (
        <p className="field-hint">No hay servicios disponibles para estas especialidades.</p>
      )}
      {selection && load.status === 'ready' && load.services.length > 0 && (
        <ul className="specialty-services-list">
          {load.services.map((service) => (
            <li key={service.id}>
              <span>{service.name}</span>
              <span className="field-hint">{service.durationMinutes} min</span>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
