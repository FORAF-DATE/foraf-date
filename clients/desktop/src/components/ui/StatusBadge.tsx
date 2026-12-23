interface StatusBadgeProps {
  active: boolean
  activeLabel?: string
  inactiveLabel?: string
}

/** The green or grey pill that tells whether a record is in use. */
export default function StatusBadge({ active, activeLabel = 'Activo', inactiveLabel = 'Inactivo' }: StatusBadgeProps) {
  return (
    <span className={active ? 'badge badge-active' : 'badge badge-inactive'}>
      {active ? activeLabel : inactiveLabel}
    </span>
  )
}
