import { CardElement, useElements, useStripe } from '@stripe/react-stripe-js'
import { useState, type FormEvent } from 'react'
import Button from '../../components/ui/Button'
import type { CardResult } from '../../hooks/usePayment'

interface CardFormProps {
  clientSecret: string
  label: string
  onSending: () => void
  onAnswer: (result: CardResult) => void
}

/** The card goes straight from Stripe's fields to Stripe; the app never sees it. */
export default function CardForm({ clientSecret, label, onSending, onAnswer }: CardFormProps) {
  const stripe = useStripe()
  const elements = useElements()
  const [sending, setSending] = useState(false)

  async function pay(event: FormEvent) {
    event.preventDefault()
    const card = elements?.getElement(CardElement)
    if (!stripe || !card || sending) return
    setSending(true)
    onSending()
    try {
      const { error } = await stripe.confirmCardPayment(clientSecret, { payment_method: { card } })
      // Any other failure may have reached Stripe, so it is checked instead of paid again.
      if (error?.type === 'validation_error') onAnswer('missing')
      else if (error?.type === 'card_error') onAnswer('rejected')
      else onAnswer('accepted')
    } catch {
      onAnswer('accepted')
    } finally {
      setSending(false)
    }
  }

  return (
    <form onSubmit={pay}>
      <div className="card-field"><CardElement options={{ hidePostalCode: true }} /></div>
      <div className="button-row">
        <Button type="submit" disabled={!stripe || sending}>{sending ? 'Pagando…' : label}</Button>
      </div>
    </form>
  )
}
