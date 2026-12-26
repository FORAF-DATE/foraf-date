import Button from './Button'

interface Option {
  id: string
  label: string
  detail?: string | null
}

interface OptionListProps {
  options: Option[]
  selectedId?: string
  onSelect: (id: string) => void
}

export default function OptionList({ options, selectedId, onSelect }: OptionListProps) {
  return (
    <ul className="booking-options">
      {options.map((option) => (
        <li key={option.id}>
          <Button
            className="booking-option"
            aria-pressed={option.id === selectedId}
            onClick={() => onSelect(option.id)}
          >
            <strong>{option.label}</strong>
            {option.detail && <span>{option.detail}</span>}
          </Button>
        </li>
      ))}
    </ul>
  )
}
