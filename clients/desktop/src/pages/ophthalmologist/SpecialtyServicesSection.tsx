import { FormError, Loading } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import SpecialtyServiceList from '../../components/ui/SpecialtyServiceList'
import { useSpecialtyServices } from '../../hooks/useSpecialtyServices'
import type { OfferedService } from '../../types/specialist'

interface SpecialtyServicesSectionProps {
  specialtyIds: string[]
  /** The services the specialist chose; empty means all of them. */
  selectedIds: string[]
  /** Given while editing. */
  onToggle?: (serviceId: string) => void
  onLoaded?: (services: OfferedService[] | null) => void
}

export default function SpecialtyServicesSection({ specialtyIds, selectedIds, onToggle, onLoaded }: SpecialtyServicesSectionProps) {
  const { load, hasSelection, wasListed, retry } = useSpecialtyServices(specialtyIds, onLoaded)

  // Read-only, only what the specialist attends is shown.
  const services = load.status !== 'ready' ? []
    : onToggle || selectedIds.length === 0 ? load.services
      : load.services.filter((service) => selectedIds.includes(service.id))
  const withdrawn = Boolean(onToggle) && load.status === 'ready'
    && selectedIds.some((id) => wasListed(id) && !load.services.some((service) => service.id === id))

  return (
    <section className="specialty-services" aria-labelledby="specialty-services-title">
      <h2 id="specialty-services-title">Servicios</h2>
      {onToggle && (
        <p className="field-hint">
          Si no marcas ninguno, atenderás todos los servicios de tu especialidad. Márcalos solo si quieres atender algunos.
        </p>
      )}
      <FormError message={withdrawn ? 'Un servicio que marcaste no está disponible temporalmente.' : null} />
      {!hasSelection && <p className="field-hint">Marca una especialidad para ver sus servicios.</p>}
      {hasSelection && load.status === 'loading' && <Loading message="Cargando servicios…" />}
      {hasSelection && load.status === 'error' && <LoadError message="No se pudieron cargar los servicios. Puedes guardar tu perfil igualmente." onRetry={retry} />}
      {hasSelection && load.status === 'ready' && services.length === 0 && (
        <p className="field-hint">
          {!onToggle && selectedIds.length > 0
            ? 'Los servicios que marcaste no están disponibles temporalmente.'
            : 'No hay servicios disponibles para estas especialidades.'}
        </p>
      )}
      {hasSelection && services.length > 0 && (
        <SpecialtyServiceList services={services} selectedIds={selectedIds} onToggle={onToggle} />
      )}
    </section>
  )
}
