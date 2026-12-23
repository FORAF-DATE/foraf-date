import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import ConfirmDialog from '../../components/ui/ConfirmDialog'
import { useApiError } from '../../hooks/useApiError'
import { useStaffSession } from '../../hooks/useStaffSession'
import { useCatalogVersion } from '../../hooks/useAgendaVersion'
import { changeServiceStatus, listServices, listSpecialties } from '../../services/catalogService'
import type { CatalogService, Specialty } from '../../types/catalog'
import { ADMINISTRATOR_ROLE, canReadCatalog } from '../../utils/roles'
import {
  emptyFilters,
  filterServices,
  formatPrice,
  type ServiceFilters,
  type StatusFilter,
} from '../../utils/catalogForm'
import ServiceDetailPanel from '../../components/ui/ServiceDetailPanel'

type LoadState =
  | { status: 'loading' }
  | { status: 'ready'; services: CatalogService[]; specialties: Specialty[] }
  | { status: 'error'; message: string }

type DialogState =
  | { kind: 'none' }
  | { kind: 'status'; service: CatalogService }

/** Administration manages the catalog; reception only reads it; any other role has no access. */
export default function CatalogPage() {
  const session = useStaffSession()
  if (!canReadCatalog(session.role)) {
    return (
      <section className="content-card content-card-narrow">
        <h1>Servicios</h1>
        <p className="form-error" role="alert">No tienes acceso a esta sección. Solo está disponible para administración y recepción.</p>
        <Link className="btn btn-secondary" to="/panel">Volver al inicio</Link>
      </section>
    )
  }
  return <CatalogManager canManage={session.role === ADMINISTRATOR_ROLE} />
}

function CatalogManager({ canManage }: { canManage: boolean }) {
  const describeError = useApiError()
  const [load, setLoad] = useState<LoadState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const [filters, setFilters] = useState<ServiceFilters>(emptyFilters)
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [dialog, setDialog] = useState<DialogState>({ kind: 'none' })
  const [notice, setNotice] = useState<string | null>(null)
  const [statusBusy, setStatusBusy] = useState(false)
  const [statusError, setStatusError] = useState<string | null>(null)
  const catalogVersion = useCatalogVersion()

  useEffect(() => {
    let active = true
    setLoad({ status: 'loading' })
    Promise.all([listServices(), listSpecialties()])
      .then(([services, specialties]) => { if (active) setLoad({ status: 'ready', services, specialties }) })
      .catch((error: unknown) => { if (active) setLoad({ status: 'error', message: describeError(error).message }) })
    return () => { active = false }
  }, [attempt, describeError])

  // A service changed on another screen: read again without hiding the list or touching the filters.
  useEffect(() => {
    if (catalogVersion === 0) return
    let active = true
    Promise.all([listServices(), listSpecialties()])
      .then(([services, specialties]) => { if (active) setLoad({ status: 'ready', services, specialties }) })
      .catch((error: unknown) => { if (active) describeError(error) })
    return () => { active = false }
  }, [catalogVersion, describeError])

  const services = load.status === 'ready' ? load.services : []
  const specialties = load.status === 'ready' ? load.specialties : []
  const visible = useMemo(() => filterServices(services, filters), [services, filters])
  const selected = services.find((service) => service.id === selectedId) ?? null
  const specialtyName = useCallback(
    (id: string) => specialties.find((specialty) => specialty.id === id)?.name ?? 'Especialidad desconocida',
    [specialties],
  )

  function replaceService(updated: CatalogService) {
    setLoad((current) => {
      if (current.status !== 'ready') return current
      const exists = current.services.some((service) => service.id === updated.id)
      return {
        ...current,
        services: exists
          ? current.services.map((service) => (service.id === updated.id ? updated : service))
          : [...current.services, updated],
      }
    })
  }

  async function handleConfirmStatus() {
    if (dialog.kind !== 'status') return
    const target = dialog.service
    setStatusBusy(true)
    setStatusError(null)
    try {
      replaceService(await changeServiceStatus(target.id, !target.active))
      setDialog({ kind: 'none' })
      setNotice(target.active ? 'Desactivado correctamente.' : 'Activado correctamente.')
    } catch (error) {
      setStatusError(describeError(error).message)
    } finally {
      setStatusBusy(false)
    }
  }

  function openStatusDialog(service: CatalogService) {
    setStatusError(null)
    setNotice(null)
    setDialog({ kind: 'status', service })
  }

  function selectService(id: string) {
    setSelectedId(id)
  }

  // With the detail panel open the table has less room: the fields the panel already shows are folded away.
  const compact = selected !== null
  // The list is sorted by name, so a service that was just saved can land far from the top: bring it into view.
  const selectedRow = useCallback((row: HTMLTableRowElement | null) => {
    if (row && typeof row.scrollIntoView === 'function') row.scrollIntoView({ block: 'nearest' })
  }, [])

  const closeDialog = useCallback(() => setDialog({ kind: 'none' }), [])
  const filtersActive = filters.query.trim() !== '' || filters.specialtyId !== '' || filters.status !== 'ALL'

  return (
    <div className={selected ? 'catalog catalog-with-detail' : 'catalog'}>
      <section className="content-card catalog-main">
        <div className="page-header">
          <div>
            <h1>Servicios</h1>
            <p className="subtitle">
              {canManage
                ? 'Revisa los servicios, actívalos o desactívalos y mira qué especialistas pueden atenderlos. El precio es el mismo para todos.'
                : 'Revisa los servicios que atiende la fundación.'}
            </p>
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
                  placeholder="Código o nombre del servicio"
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
              {canManage && (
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
              )}
            </div>

            {services.length === 0 ? (
              <div className="empty-state">
                <p>No hay información para mostrar.</p>
              </div>
            ) : visible.length === 0 ? (
              <div className="empty-state">
                <p>Ningún resultado coincide con los filtros.</p>
                {filtersActive && (
                  <button type="button" className="btn btn-secondary" onClick={() => setFilters(emptyFilters)}>Limpiar filtros</button>
                )}
              </div>
            ) : (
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
                    {visible.map((service) => (
                      <tr
                        key={service.id}
                        ref={service.id === selectedId ? selectedRow : undefined}
                        className={service.id === selectedId ? 'row-selected' : undefined}
                      >
                        {!compact && <td className="mono col-wide">{service.code}</td>}
                        <td>
                          <button type="button" className="link-button" onClick={() => selectService(service.id)}>
                            {service.name}
                          </button>
                          {compact && <span className="cell-sub">{service.code} · {specialtyName(service.specialtyId)}</span>}
                          {!compact && <span className="cell-sub cell-narrow" data-text={`${service.code} · ${service.durationMinutes} min`} />}
                          {!compact && <span className="cell-sub cell-narrowest" data-text={specialtyName(service.specialtyId)} />}
                        </td>
                        {!compact && <td className="col-narrowest">{specialtyName(service.specialtyId)}</td>}
                        {!compact && <td className="num col-wide">{service.durationMinutes} min</td>}
                        <td className="num">{formatPrice(service.price)}</td>
                        {canManage && (
                          <td>
                            <span className={service.active ? 'badge badge-active' : 'badge badge-inactive'}>
                              {service.active ? 'Activo' : 'Inactivo'}
                            </span>
                          </td>
                        )}
                        {canManage && (
                          <td className="row-actions">
                            <button type="button" className="btn btn-small" onClick={() => openStatusDialog(service)}
                              aria-label={`${service.active ? 'Desactivar' : 'Activar'} ${service.name}`}>
                              {service.active ? 'Desactivar' : 'Activar'}
                            </button>
                          </td>
                        )}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </>
        )}
      </section>

      {selected && load.status === 'ready' && (
        <ServiceDetailPanel
          service={selected}
          specialties={specialties}
          canManage={canManage}
          onToggleStatus={() => openStatusDialog(selected)}
          onClose={() => setSelectedId(null)}
        />
      )}

      {dialog.kind === 'status' && (
        <ConfirmDialog
          title={dialog.service.active ? 'Confirmar desactivación' : 'Confirmar activación'}
          message={dialog.service.active
            ? `${dialog.service.name}: dejará de mostrarse al agendar y no se podrá reservar.`
            : `${dialog.service.name}: volverá a mostrarse al agendar.`}
          confirmLabel={dialog.service.active ? 'Desactivar' : 'Activar'}
          busyLabel="Guardando..."
          busy={statusBusy}
          error={statusError}
          onConfirm={() => void handleConfirmStatus()}
          onCancel={closeDialog}
        />
      )}
    </div>
  )
}
