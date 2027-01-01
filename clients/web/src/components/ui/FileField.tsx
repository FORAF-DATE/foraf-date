import type { InputHTMLAttributes } from 'react'

interface FileFieldProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'type' | 'onChange'> {
  id: string
  label: string
  onFile: (file: File) => void
}

/** Picks one file and hands it over; the same file can be chosen again, for example after a failure. */
export default function FileField({ id, label, onFile, ...input }: FileFieldProps) {
  return (
    <span className="field">
      <label htmlFor={id}>{label}</label>
      <input id={id} type="file" {...input}
        onChange={(event) => {
          const file = event.target.files?.[0]
          event.target.value = ''
          if (file) onFile(file)
        }} />
    </span>
  )
}
