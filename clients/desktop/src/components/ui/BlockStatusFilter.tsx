export default function BlockStatusFilter<T extends string>({ value, onChange }: { value: T; onChange: (value: T) => void }) {
  return (
    <div className="toolbar">
      <div className="toolbar-field">
        <label htmlFor="block-status-filter">Estado</label>
        <select id="block-status-filter" value={value} onChange={(event) => onChange(event.target.value as T)}>
          <option value="ACTIVE">Activos</option>
          <option value="RELEASED">Liberados</option>
          <option value="ALL">Todos</option>
        </select>
      </div>
    </div>
  )
}
