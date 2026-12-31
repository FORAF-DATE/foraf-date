import ConfirmDialog from '../../components/ui/ConfirmDialog'
import { Loading, NoData, NoMatches, SuccessNotice } from '../../components/ui/Feedback'
import FilterToolbar from '../../components/ui/FilterToolbar'
import LoadError from '../../components/ui/LoadError'
import PageHeader from '../../components/ui/PageHeader'
import ServiceDetailPanel from '../../components/ui/ServiceDetailPanel'
import ServiceTable from '../../components/ui/ServiceTable'
import { useCatalog } from '../../hooks/useCatalog'
import { useServiceBrowser } from '../../hooks/useServiceBrowser'
import { useServiceStatusChange } from '../../hooks/useServiceStatusChange'
import { useStaffSession } from '../../hooks/useStaffSession'
import { emptyListFilters, hasActiveFilters } from '../../utils/listFilters'
import { isAdministrator } from '../../utils/roles'
import CompatibleSpecialistsSection from './CompatibleSpecialistsSection'

/** Administration manages the catalog; reception only reads it. */
export default function CatalogPage() {
  const canManage = isAdministrator(useStaffSession().role)
  const catalog = useCatalog()
  const browser = useServiceBrowser(catalog.services)
  const status = useServiceStatusChange(catalog.replaceService)
  const { state } = catalog
  const { selected } = browser
  const { confirmation } = status

  return (
    <div className={selected ? 'catalog catalog-with-detail' : 'catalog'}>
      <section className="content-card catalog-main">
        <PageHeader
          title="Servicios"
          subtitle={canManage
            ? 'Revisa los servicios, actívalos o desactívalos y mira qué especialistas pueden atenderlos. El precio es el mismo para todos.'
            : 'Revisa los servicios que atiende la fundación.'}
        />

        <SuccessNotice message={status.notice} />

        {state.status === 'loading' && <Loading />}

        {state.status === 'error' && <LoadError message={state.message} onRetry={catalog.reload} />}

        {state.status === 'ready' && (
          <>
            <FilterToolbar
              filters={browser.filters}
              onChange={browser.setFilters}
              searchPlaceholder="Código o nombre del servicio"
              specialties={catalog.specialties}
              showStatus={canManage}
            />

            {catalog.services.length === 0 ? (
              <NoData />
            ) : browser.visible.length === 0 ? (
              <NoMatches onClear={hasActiveFilters(browser.filters) ? () => browser.setFilters(emptyListFilters) : null} />
            ) : (
              <ServiceTable
                services={browser.visible}
                selectedId={browser.selectedId}
                compact={selected !== null}
                canManage={canManage}
                specialtyName={catalog.specialtyName}
                onSelect={browser.setSelectedId}
                onToggleStatus={status.ask}
              />
            )}
          </>
        )}
      </section>

      {selected && state.status === 'ready' && (
        <ServiceDetailPanel
          service={selected}
          specialtyName={catalog.specialtyName}
          canManage={canManage}
          specialists={canManage && <CompatibleSpecialistsSection service={selected} specialtyName={catalog.specialtyName} />}
          onToggleStatus={() => status.ask(selected)}
          onClose={() => browser.setSelectedId(null)}
        />
      )}

      {confirmation.target && (
        <ConfirmDialog
          title={confirmation.target.active ? 'Confirmar desactivación' : 'Confirmar activación'}
          message={confirmation.target.active
            ? `${confirmation.target.name}: dejará de mostrarse al agendar y no se podrá reservar. Sus citas pendientes se cancelarán y lo pagado se devolverá; reactivarlo no las recupera.`
            : `${confirmation.target.name}: volverá a mostrarse al agendar.`}
          confirmLabel={confirmation.target.active ? 'Desactivar' : 'Activar'}
          busy={confirmation.busy}
          error={confirmation.error}
          onConfirm={() => void status.confirm()}
          onCancel={confirmation.close}
        />
      )}
    </div>
  )
}
