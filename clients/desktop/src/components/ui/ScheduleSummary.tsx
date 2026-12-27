import { DAYS, describeDay, type DayRanges } from '../../utils/scheduleForm'

export default function ScheduleSummary({ week, dates }: { week: DayRanges; dates: Record<number, string> }) {
  return (
    <dl className="schedule-summary">
      {DAYS.map(({ day, label }) => (
        <div key={day}>
          <dt>{label} <span className="field-hint">{dates[day]}</span></dt>
          <dd>{describeDay(week[day])}</dd>
        </div>
      ))}
    </dl>
  )
}
