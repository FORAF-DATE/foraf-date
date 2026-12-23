import type { ButtonHTMLAttributes } from 'react'

/** The button of the app. It does not submit a form unless `type="submit"` is asked for. */
export default function Button({ type = 'button', ...props }: ButtonHTMLAttributes<HTMLButtonElement>) {
  return <button type={type} {...props} />
}
