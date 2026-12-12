import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import ConfirmDialog from '../../components/ConfirmDialog'
import { useApiError } from '../../hooks/useApiError'
import { useStaffSession } from '../../hooks/useStaffSession'
import { changeServiceStatus, listServices, listSpecialties } from '../../services/catalogApi'
import type { CatalogService, Specialty } from '../../types/catalog'
import { ADMINISTRATOR_ROLE } from '../../utils/navigation'
import {
  emptyFilters,
  filterServices,
  formatPrice,
  type ServiceFilters,
  type StatusFilter,
} from './catalogForm'
import ServiceDetailPanel, { type DetailOrigin } from './ServiceDetailPanel'
import ServiceFormDialog from './ServiceFormDialog'

type LoadState =
  | { status: 'loading' }
  | { status: 'ready'; services: CatalogService[]; specialties: Specialty[] }
  | { status: 'error'; message: string }

type DialogState =
  | { kind: 'none' }
  | { kind: 'form'; service?: CatalogService }
  | { kind: 'status'; service: CatalogService }

/** The catalog is a management area: it is only available to administration. */
export default function CatalogPage() {
  const session = useStaffSession()
  if (session.role !== ADMINISTRATOR_ROLE) {
    return (
      <section className="content-card content-card-narrow">
        <h1>Catálogo de servicios</h1>
        <p className="form-error" role="alert">No tienes acceso a esta sección. El catálogo solo está disponible para administración.</p>
        <Link className="btn btn-secondary" to="/panel">Volver al inicio</Link>
      </section>
    )
  }
  return <CatalogManager />
}

function CatalogManager() {
  const describeError = useApiError()
  const [load, setLoad] = useState<LoadState>({ status: 'loading' })
  const [attempt, setAttempt] = useState(0)
  const [filters, setFilters] = useState<ServiceFilters>(emptyFilters)
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [origin, setOrigin] = useState<DetailOrigin>('selected')
  const [dialog, setDialog] = useState<DialogState>({ kind: 'none' })
  const [notice, setNotice] = useState<string | null>(null)
  const [statusBusy, setStatusBusy] = useState(false)
  const [statusError, setStatusError] = useState<string | null>(null)

  useEffect(() => {
    let active = true
    setLoad({ status: 'loading' })
    Promise.all([listServices(), listSpecialties()])
      .then(([services, specialties]) => { if (active) setLoad({ status: 'ready', services, specialties }) })
      .catch((error: unknown) => { if (active) setLoad({ status: 'error', message: describeError(error).message }) })
    return () => { active = false }
  }, [attempt, describeError])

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

  function handleSaved(saved: CatalogService) {
    const created = dialog.kind === 'form' && !dialog.service
    replaceService(saved)
    setSelectedId(saved.id)
    setOrigin(created ? 'created' : 'updated')
    setDialog({ kind: 'none' })
    setNotice(created ? 'Servicio creado.' : 'Servicio actualizado.')
  }

  async function handleConfirmStatus() {
    if (dialog.kind !== 'status') return
    const target = dialog.service
    setStatusBusy(true)
    setStatusError(null)
    try {
      replaceService(await changeServiceStatus(target.id, !target.active))
      setDialog({ kind: 'none' })
      setNotice(target.active ? 'Servicio desactivado.' : 'Servicio activado.')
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

  function openForm(service?: CatalogService) {
    setNotice(null)
    setDialog({ kind: 'form', service })
  }

  function selectService(id: string) {
    setOrigin('selected')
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
            <h1>Catálogo de servicios</h1>
            <p className="subtitle">Administra los servicios oftalmológicos, sus precios y las especialidades que pueden realizarlos.</p>
          </div>
          {load.status === 'ready' && (
            <button type="button" className="btn btn-primary" onClick={() => openForm()}>Nuevo servicio</button>
          )}
        </div>

        {notice && <p className="notice-success" role="status">{notice}</p>}

        {load.status === 'loading' && <p role="status" className="field-hint">Cargando el catálogo…</p>}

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

            {services.length === 0 ? (
              <div className="empty-state">
                <p>Aún no hay servicios en el catálogo.</p>
                <button type="button" className="btn btn-primary" onClick={() => openForm()}>Crear el primer servicio</button>
              </div>
            ) : visible.length === 0 ? (
              <div className="empty-state">
                <p>Ningún servicio coincide con los filtros.</p>
                {filtersActive && (
                  <button type="button" className="btn btn-secondary" onClick={() => setFilters(emptyFilters)}>Limpiar filtros</button>
                )}
              </div>
            ) : (
              <div className="table-wrap">
                <table className="data-table">
                  <caption className="visually-hidden">Servicios del catálogo</caption>
                  <thead>
                    <tr>
                      {!compact && <th scope="col">Código</th>}
                      <th scope="col">Servicio</th>
                      {!compact && <th scope="col">Especialidad</th>}
                      {!compact && <th scope="col" className="num">Duración</th>}
                      <th scope="col" className="num">Precio</th>
                      <th scope="col">Estado</th>
                      <th scope="col"><span className="visually-hidden">Acciones</span></th>
                    </tr>
                  </thead>
                  <tbody>
                    {visible.map((service) => (
                      <tr
                        key={service.id}
                        ref={service.id === selectedId ? selectedRow : undefined}
                        className={service.id === selectedId ? 'row-selected' : undefined}
                      >
                        {!compact && <td className="mono">{service.code}</td>}
                        <td>
                          <button type="button" className="link-button" onClick={() => selectService(service.id)}>
                            {service.name}
                          </button>
                          {compact && <span className="cell-sub">{service.code} · {specialtyName(service.specialtyId)}</span>}
                        </td>
                        {!compact && <td>{specialtyName(service.specialtyId)}</td>}
                        {!compact && <td className="num">{service.durationMinutes} min</td>}
                        <td className="num">{formatPrice(service.price)}</td>
                        <td>
                          <span className={service.active ? 'badge badge-active' : 'badge badge-inactive'}>
                            {service.active ? 'Activo' : 'Inactivo'}
                          </span>
                        </td>
                        <td className="row-actions">
                          <button type="button" className="btn btn-small" onClick={() => openForm(service)}
                            aria-label={`Editar ${service.name}`}>Editar</button>
                          <button type="button" className="btn btn-small" onClick={() => openStatusDialog(service)}
                            aria-label={`${service.active ? 'Desactivar' : 'Activar'} ${service.name}`}>
                            {service.active ? 'Desactivar' : 'Activar'}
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
      </section>

      {selected && load.status === 'ready' && (
        <ServiceDetailPanel
          service={selected}
          origin={origin}
          specialties={specialties}
          onEdit={() => openForm(selected)}
          onToggleStatus={() => openStatusDialog(selected)}
          onClose={() => setSelectedId(null)}
        />
      )}

      {dialog.kind === 'form' && load.status === 'ready' && (
        <ServiceFormDialog service={dialog.service} specialties={specialties} onSaved={handleSaved} onClose={closeDialog} />
      )}

      {dialog.kind === 'status' && (
        <ConfirmDialog
          title={dialog.service.active ? 'Desactivar servicio' : 'Activar servicio'}
          message={dialog.service.active
            ? `«${dialog.service.name}» dejará de mostrarse a los pacientes y no se podrá reservar.`
            : `«${dialog.service.name}» volverá a mostrarse a los pacientes.`}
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
