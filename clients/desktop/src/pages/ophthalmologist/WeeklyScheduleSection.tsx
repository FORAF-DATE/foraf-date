import Button from '../../components/ui/Button'
import { Loading, SuccessNotice } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import PageHeader from '../../components/ui/PageHeader'
import ScheduleForm from '../../components/ui/ScheduleForm'
import ScheduleSummary from '../../components/ui/ScheduleSummary'
import { useScheduleEditor } from '../../hooks/useScheduleEditor'
import { useWeeklySchedule } from '../../hooks/useWeeklySchedule'
import { todayInClinic } from '../../utils/clinicTime'
import { weekDates, weekFromSlots } from '../../utils/scheduleForm'

/** The weekly attention hours of a specialist: shown read-only and edited on demand. */
export default function WeeklyScheduleSection({ specialistId, version, readOnly }: { specialistId: string; version: number; readOnly: boolean }) {
  const schedule = useWeeklySchedule(specialistId, version)
  const editor = useScheduleEditor(specialistId, readOnly, schedule.saved, version)
  const { load } = schedule
  const saved = weekFromSlots(load.status === 'ready' ? load.schedule.schedules : [])

  const dates = weekDates(todayInClinic())

  function startEditing() {
    schedule.forgetChange()
    editor.start(saved)
  }

  return (
    <section className="profile-section" aria-labelledby="schedule-title">
      <PageHeader
        sectionId="schedule-title"
        title="Horario semanal"
        subtitle={`Atiendes de lunes a viernes, de ${editor.hours.opening} a ${editor.hours.closing}. Desactiva los días que no vas y bloquea las horas sueltas.`}
        action={load.status === 'ready' && !editor.editing && !readOnly && (
          <Button className="btn btn-primary" onClick={startEditing}>Editar horario</Button>
        )}
      />

      <p className="field-hint">Semana del {dates[1]} al {dates[5]}. El horario se repite todas las semanas.</p>

      {load.status === 'loading' && <Loading />}

      {load.status === 'error' && <LoadError message={load.message} onRetry={schedule.retry} />}

      {load.status === 'ready' && <SuccessNotice message={editor.notice} />}

      {load.status === 'ready' && !editor.editing && (
        <>
          {load.schedule.schedules.length === 0 && <p className="field-hint">No tienes días de atención activos.</p>}
          <ScheduleSummary week={saved} dates={dates} />
        </>
      )}

      {load.status === 'ready' && editor.editing && !readOnly && (
        <ScheduleForm
          hours={editor.hours}
          week={editor.week}
          dates={dates}
          formError={editor.formError}
          saving={editor.saving}
          changedElsewhere={schedule.changedElsewhere}
          onToggleDay={editor.toggleDay}
          onSubmit={(event) => void editor.save(event)}
          onCancel={editor.cancel}
        />
      )}
    </section>
  )
}
