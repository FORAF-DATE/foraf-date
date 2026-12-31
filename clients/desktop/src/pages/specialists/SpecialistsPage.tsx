import ConfirmDialog from '../../components/ui/ConfirmDialog'
import { Loading, NoData, NoMatches, SuccessNotice } from '../../components/ui/Feedback'
import FilterToolbar from '../../components/ui/FilterToolbar'
import LoadError from '../../components/ui/LoadError'
import PageHeader from '../../components/ui/PageHeader'
import SpecialistTable from '../../components/ui/SpecialistTable'
import { useSpecialistFilters } from '../../hooks/useSpecialistFilters'
import { useSpecialists } from '../../hooks/useSpecialists'
import { useSpecialistStatusChange } from '../../hooks/useSpecialistStatusChange'
import { emptyListFilters, hasActiveFilters } from '../../utils/listFilters'

/** Administration sees every profile the ophthalmologists filled in and activates or deactivates them. */
export default function SpecialistsPage() {
  const directory = useSpecialists()
  const list = useSpecialistFilters(directory.specialists)
  const status = useSpecialistStatusChange(directory.replaceSpecialist)
  const { state } = directory
  const { confirmation } = status

  return (
    <section className="content-card">
      <PageHeader title="Especialistas" subtitle="Revisa los perfiles que registraron los oftalmólogos y actívalos o desactívalos." />

      <SuccessNotice message={status.notice} />

      {state.status === 'loading' && <Loading />}

      {state.status === 'error' && <LoadError message={state.message} onRetry={directory.reload} />}

      {state.status === 'ready' && (
        <>
          <FilterToolbar
            filters={list.filters}
            onChange={list.setFilters}
            searchPlaceholder="Nombre o número de licencia"
            specialties={directory.specialties}
          />

          {directory.specialists.length === 0 ? (
            <NoData />
          ) : list.visible.length === 0 ? (
            <NoMatches onClear={hasActiveFilters(list.filters) ? () => list.setFilters(emptyListFilters) : null} />
          ) : (
            <SpecialistTable specialists={list.visible} onToggleStatus={status.ask} />
          )}
        </>
      )}

      {confirmation.target && (
        <ConfirmDialog
          title={confirmation.target.status === 'ACTIVE' ? 'Confirmar desactivación' : 'Confirmar activación'}
          message={confirmation.target.status === 'ACTIVE'
            ? `${confirmation.target.fullName}: dejará de aparecer al agendar y no recibirá citas nuevas. Sus citas deberán reprogramarse; las de servicios que nadie más atienda se cancelarán y lo pagado se devolverá.`
            : `${confirmation.target.fullName}: volverá a aparecer al agendar.`}
          confirmLabel={confirmation.target.status === 'ACTIVE' ? 'Desactivar' : 'Activar'}
          busy={confirmation.busy}
          error={confirmation.error}
          onConfirm={() => void status.confirm()}
          onCancel={confirmation.close}
        />
      )}
    </section>
  )
}
