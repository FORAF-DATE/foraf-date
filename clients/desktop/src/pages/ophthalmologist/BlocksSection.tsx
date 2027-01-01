import { useClinicHours } from '../../hooks/useClinicHours'
import BlockStatusFilter from '../../components/ui/BlockStatusFilter'
import BlockTable from '../../components/ui/BlockTable'
import Button from '../../components/ui/Button'
import { Loading, NoData, SuccessNotice } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import PageHeader from '../../components/ui/PageHeader'
import { useBlocks } from '../../hooks/useBlocks'
import type { Specialist } from '../../types/specialist'
import BlockDialog from './BlockDialog'
import ReleaseDialog from './ReleaseDialog'

/** Temporary blocks of the agenda (surgery, absence, training…): created in a dialog and released after confirming. */
export default function BlocksSection({ specialist, version, readOnly }: { specialist: Specialist; version: number; readOnly: boolean }) {
  const hours = useClinicHours(version)
  const specialistId = specialist.id
  const blocks = useBlocks(specialistId, version, readOnly)
  const { state } = blocks

  return (
    <section className="profile-section" aria-labelledby="blocks-title">
      <PageHeader
        sectionId="blocks-title"
        title="Bloqueos"
        subtitle={`Horas en las que no atiendes por una cirugía, una ausencia u otro motivo, de lunes a viernes entre las ${hours.opening} y las ${hours.closing}. Libéralos cuando ya no apliquen.`}
        action={state.status === 'ready' && !readOnly && (
          <Button className="btn btn-primary" onClick={blocks.startCreating}>Nuevo bloqueo</Button>
        )}
      />

      <SuccessNotice message={blocks.notice} />

      {state.status === 'loading' && <Loading />}

      {state.status === 'error' && <LoadError message={state.message} onRetry={blocks.reload} />}

      {state.status === 'ready' && (
        <>
          <BlockStatusFilter value={blocks.filter} onChange={blocks.setFilter} />
          {blocks.visible.length === 0
            ? <NoData />
            : <BlockTable blocks={blocks.visible} readOnly={readOnly} onRelease={blocks.askRelease} />}
        </>
      )}

      {blocks.creating && (
        <BlockDialog specialist={specialist} onClose={blocks.stopCreating} onCreated={blocks.created} />
      )}

      {blocks.releasing && (
        <ReleaseDialog specialistId={specialistId} block={blocks.releasing}
          onClose={blocks.stopReleasing} onReleased={blocks.released} />
      )}
    </section>
  )
}
