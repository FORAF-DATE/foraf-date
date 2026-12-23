import Button from '../../components/ui/Button'
import { Loading, SuccessNotice } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import PageHeader from '../../components/ui/PageHeader'
import ScheduleForm from '../../components/ui/ScheduleForm'
import ScheduleSummary from '../../components/ui/ScheduleSummary'
import { useScheduleEditor } from '../../hooks/useScheduleEditor'
import { useWeeklySchedule } from '../../hooks/useWeeklySchedule'
import { weekFromSlots } from '../../utils/scheduleForm'

/** The weekly attention hours of a specialist: shown read-only and edited on demand. */
export default function WeeklyScheduleSection({ specialistId, version, readOnly }: { specialistId: string; version: number; readOnly: boolean }) {
  const schedule = useWeeklySchedule(specialistId, version)
  const editor = useScheduleEditor(specialistId, readOnly, schedule.saved)
  const { load } = schedule
  const saved = weekFromSlots(load.status === 'ready' ? load.schedule.schedules : [])

  function startEditing() {
    schedule.forgetChange()
    editor.start(saved)
  }

  return (
    <section className="profile-section" aria-labelledby="schedule-title">
      <PageHeader
        sectionId="schedule-title"
        title="Horario semanal"
        subtitle="Los días y las horas en los que atiendes. Puedes agregar varios tramos por día."
        action={load.status === 'ready' && !editor.editing && !readOnly && (
          <Button className="btn btn-primary" onClick={startEditing}>Editar horario</Button>
        )}
      />

      {load.status === 'loading' && <Loading />}

      {load.status === 'error' && <LoadError message={load.message} onRetry={schedule.retry} />}

      {load.status === 'ready' && <SuccessNotice message={editor.notice} />}

      {load.status === 'ready' && !editor.editing && (
        <>
          {load.schedule.schedules.length === 0 && <p className="field-hint">Aún no has definido tu horario.</p>}
          <ScheduleSummary week={saved} />
        </>
      )}

      {load.status === 'ready' && editor.editing && !readOnly && (
        <ScheduleForm
          week={editor.week}
          dayErrors={editor.dayErrors}
          formError={editor.formError}
          saving={editor.saving}
          changedElsewhere={schedule.changedElsewhere}
          onChangeRange={editor.updateRange}
          onAddRange={editor.addRange}
          onRemoveRange={editor.removeRange}
          onSubmit={(event) => void editor.save(event)}
          onCancel={editor.cancel}
        />
      )}
    </section>
  )
}
