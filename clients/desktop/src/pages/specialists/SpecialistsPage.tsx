import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import ConfirmDialog from '../../components/ui/ConfirmDialog'
import { useAgendaVersion, useCatalogVersion } from '../../hooks/useAgendaVersion'
import { useApiError } from '../../hooks/useApiError'
import { useStaffSession } from '../../hooks/useStaffSession'
import { listSpecialties } from '../../services/catalogService'
import { changeSpecialistStatus, listSpecialists } from '../../services/specialistService'
import type { Specialty } from '../../types/catalog'
import type { Specialist } from '../../types/specialist'
import { ADMINISTRATOR_ROLE } from '../../utils/roles'
import {
  emptySpecialistFilters,
  filterSpecialists,
  type SpecialistFilters,
  type StatusFilter,
} from '../../utils/specialistForm'

type LoadState =
  | { status: 'loading' }
  | { status: 'ready'; specialists: Specialist[]; specialties: Specialty[] }
  | { status: 'error'; message: string }

const describeSpecialties = (specialist: Specialist) => specialist.specialties.map((specialty) => specialty.name).join(', ')

/** Without a selection the specialist attends every service of their specialties. */
function describeServices(specialist: Specialist) {
  if (specialist.services.length === 0) return 'Todos'
  const names = specialist.services.flatMap((service) => service.name ?? [])
  return names.length > 0 ? names.join(', ') : 'No disponibles'
}

/** Administration sees every profile the ophthalmologists filled in and activates or deactivates them. */
export default function SpecialistsPage() {
  const session = useStaffSession()
  if (session.role !== ADMINISTRATOR_ROLE) {
    return (
      <section className="content-card content-card-narrow">
        <h1>Especialistas</h1>
        <p className="form-error" role="alert">No tienes acceso a esta sección. Solo está disponible para administración.</p>
        <Link className="btn btn-secondary" to="/panel">Volver al inicio</Link>
      </section>
    )
  }
  return <SpecialistDirectory />
}

function SpecialistDirectory() {
  const describeError = useApiError()
  const [load, setLoad] = useState<LoadState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const [filters, setFilters] = useState<SpecialistFilters>(emptySpecialistFilters)
  const [target, setTarget] = useState<Specialist | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [dialogError, setDialogError] = useState<string | null>(null)
  const version = useAgendaVersion(null)
  // The names of the Servicios column come from the catalog.
  const catalogVersion = useCatalogVersion()

  useEffect(() => {
    let active = true
    setLoad({ status: 'loading' })
    Promise.all([listSpecialists(), listSpecialties()])
      .then(([specialists, specialties]) => { if (active) setLoad({ status: 'ready', specialists, specialties }) })
      .catch((error: unknown) => { if (active) setLoad({ status: 'error', message: describeError(error).message }) })
    return () => { active = false }
  }, [attempt, describeError])

  // A new `version` means a specialist changed somewhere: reload without hiding the list or touching the filters.
  useEffect(() => {
    if (version === 0 && catalogVersion === 0) return
    let active = true
    Promise.all([listSpecialists(), listSpecialties()])
      .then(([specialists, specialties]) => { if (active) setLoad({ status: 'ready', specialists, specialties }) })
      .catch((error: unknown) => { if (active) describeError(error) })
    return () => { active = false }
  }, [version, catalogVersion, describeError])

  const specialists = load.status === 'ready' ? load.specialists : []
  const specialties = load.status === 'ready' ? load.specialties : []
  const visible = useMemo(() => filterSpecialists(specialists, filters), [specialists, filters])
  const filtersActive = filters.query.trim() !== '' || filters.specialtyId !== '' || filters.status !== 'ALL'
  const closeDialog = useCallback(() => setTarget(null), [])

  function openDialog(specialist: Specialist) {
    setDialogError(null)
    setNotice(null)
    setTarget(specialist)
  }

  async function handleConfirm() {
    if (target === null) return
    const wasActive = target.status === 'ACTIVE'
    setBusy(true)
    setDialogError(null)
    try {
      const updated = await changeSpecialistStatus(target.id, wasActive ? 'INACTIVE' : 'ACTIVE')
      setLoad((current) => current.status !== 'ready' ? current : {
        ...current,
        specialists: current.specialists.map((specialist) => (specialist.id === updated.id ? updated : specialist)),
      })
      setTarget(null)
      setNotice(wasActive ? 'Desactivado correctamente.' : 'Activado correctamente.')
    } catch (error) {
      setDialogError(describeError(error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="content-card">
      <div className="page-header">
        <div>
          <h1>Especialistas</h1>
          <p className="subtitle">Revisa los perfiles que registraron los oftalmólogos y actívalos o desactívalos.</p>
        </div>
      </div>

      {notice && <p className="notice-success" role="status">{notice}</p>}

      {load.status === 'loading' && <p role="status" className="field-hint">Cargando…</p>}

      {load.status === 'error' && (
        <div className="form-error" role="alert">
          <div>{load.message}</div>
          <div className="error-retry-action">
            <button type="button" className="btn-retry-inline" onClick={() => setAttempt(attempt + 1)}>Reintentar</button>
          </div>
        </div>
      )}

      {load.status === 'ready' && (
        <>
          <div className="toolbar" role="search">
            <div className="toolbar-field toolbar-search">
              <label htmlFor="filter-query">Buscar</label>
              <input
                id="filter-query"
                type="search"
                placeholder="Nombre o número de licencia"
                value={filters.query}
                onChange={(event) => setFilters({ ...filters, query: event.target.value })}
              />
            </div>
            <div className="toolbar-field">
              <label htmlFor="filter-specialty">Especialidad</label>
              <select
                id="filter-specialty"
                value={filters.specialtyId}
                onChange={(event) => setFilters({ ...filters, specialtyId: event.target.value })}
              >
                <option value="">Todas</option>
                {specialties.map((specialty) => (
                  <option key={specialty.id} value={specialty.id}>{specialty.name}</option>
                ))}
              </select>
            </div>
            <div className="toolbar-field">
              <label htmlFor="filter-status">Estado</label>
              <select
                id="filter-status"
                value={filters.status}
                onChange={(event) => setFilters({ ...filters, status: event.target.value as StatusFilter })}
              >
                <option value="ALL">Todos</option>
                <option value="ACTIVE">Activos</option>
                <option value="INACTIVE">Inactivos</option>
              </select>
            </div>
          </div>

          {specialists.length === 0 ? (
            <div className="empty-state">
              <p>No hay información para mostrar.</p>
            </div>
          ) : visible.length === 0 ? (
            <div className="empty-state">
              <p>Ningún resultado coincide con los filtros.</p>
              {filtersActive && (
                <button type="button" className="btn btn-secondary" onClick={() => setFilters(emptySpecialistFilters)}>Limpiar filtros</button>
              )}
            </div>
          ) : (
            <div className="table-wrap">
              <table className="data-table">
                <caption className="visually-hidden">Especialistas</caption>
                <thead>
                  <tr>
                    <th scope="col">Nombre</th>
                    <th scope="col" className="col-wide">Licencia</th>
                    <th scope="col" className="col-narrowest">Especialidades</th>
                    <th scope="col" className="col-wide">Servicios</th>
                    <th scope="col">Estado</th>
                    <th scope="col"><span className="visually-hidden">Acciones</span></th>
                  </tr>
                </thead>
                <tbody>
                  {visible.map((specialist) => (
                    <tr key={specialist.id}>
                      <td>
                        {specialist.fullName}
                        <span className="cell-sub cell-narrow" data-text={specialist.professionalLicenseNumber} />
                        <span className="cell-sub cell-narrowest" data-text={describeSpecialties(specialist)} />
                        <span className="cell-sub cell-narrowest" data-text={`Servicios: ${describeServices(specialist)}`} />
                      </td>
                      <td className="mono col-wide">{specialist.professionalLicenseNumber}</td>
                      <td className="col-narrowest">
                        {describeSpecialties(specialist)}
                        <span className="cell-sub cell-narrow" data-text={`Servicios: ${describeServices(specialist)}`} />
                      </td>
                      <td className="col-wide">{describeServices(specialist)}</td>
                      <td>
                        <span className={specialist.status === 'ACTIVE' ? 'badge badge-active' : 'badge badge-inactive'}>
                          {specialist.status === 'ACTIVE' ? 'Activo' : 'Inactivo'}
                        </span>
                      </td>
                      <td className="row-actions">
                        <button type="button" className="btn btn-small" onClick={() => openDialog(specialist)}
                          aria-label={`${specialist.status === 'ACTIVE' ? 'Desactivar' : 'Activar'} ${specialist.fullName}`}>
                          {specialist.status === 'ACTIVE' ? 'Desactivar' : 'Activar'}
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </>
      )}

      {target && (
        <ConfirmDialog
          title={target.status === 'ACTIVE' ? 'Confirmar desactivación' : 'Confirmar activación'}
          message={target.status === 'ACTIVE'
            ? `${target.fullName}: dejará de aparecer al agendar y no recibirá citas nuevas.`
            : `${target.fullName}: volverá a aparecer al agendar.`}
          confirmLabel={target.status === 'ACTIVE' ? 'Desactivar' : 'Activar'}
          busyLabel="Guardando..."
          busy={busy}
          error={dialogError}
          onConfirm={() => void handleConfirm()}
          onCancel={closeDialog}
        />
      )}
    </section>
  )
}
