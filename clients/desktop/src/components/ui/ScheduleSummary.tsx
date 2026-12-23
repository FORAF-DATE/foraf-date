import { DAYS, describeDay, type DayRanges } from '../../utils/scheduleForm'

export default function ScheduleSummary({ week }: { week: DayRanges }) {
  return (
    <dl className="schedule-summary">
      {DAYS.map(({ day, label }) => (
        <div key={day}>
          <dt>{label}</dt>
          <dd>{describeDay(week[day])}</dd>
        </div>
      ))}
    </dl>
  )
}
