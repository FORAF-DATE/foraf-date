import type { InputHTMLAttributes } from 'react'

/** A labelled checkbox. */
export default function CheckField({ label, ...input }: InputHTMLAttributes<HTMLInputElement> & { label: string }) {
  return (
    <label className="check-row">
      <input type="checkbox" {...input} />
      {label}
    </label>
  )
}
