import LoadError from '../../components/ui/LoadError'
import { Loading } from '../../components/ui/Feedback'
import { useServiceSpecialists } from '../../hooks/useServiceSpecialists'
import type { CatalogService } from '../../types/catalog'

interface CompatibleSpecialistsSectionProps {
  service: CatalogService
  specialtyName: (id: string) => string
}

export default function CompatibleSpecialistsSection({ service, specialtyName }: CompatibleSpecialistsSectionProps) {
  const { state, retry } = useServiceSpecialists(service)

  return (
    <section aria-labelledby="compatible-specialists-title">
      <h3 id="compatible-specialists-title" className="detail-subtitle">Oftalmólogos disponibles</h3>
      {state.status === 'loading' && <Loading message="Cargando oftalmólogos…" />}
      {state.status === 'error' && <LoadError message={state.message} onRetry={retry} />}
      {state.status === 'ready' && (state.specialists.length === 0 ? (
        <p className="field-hint">No hay oftalmólogos disponibles.</p>
      ) : (
        <ul className="specialist-list">
          {state.specialists.map((specialist) => (
            <li key={specialist.id}>
              <span className="specialist-name">{specialist.fullName}</span>
              <span className="specialist-specialties">{specialist.specialtyIds.map(specialtyName).join(', ')}</span>
            </li>
          ))}
        </ul>
      ))}
    </section>
  )
}
