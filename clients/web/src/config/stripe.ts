import { loadStripe } from '@stripe/stripe-js/pure'
import type { Stripe } from '@stripe/stripe-js'

let loading: Promise<Stripe | null> | null = null

/** Loads Stripe.js the first time it is needed; null when this build has no publishable key. */
export function stripe(): Promise<Stripe | null> | null {
  const key = import.meta.env.VITE_STRIPE_PUBLISHABLE_KEY
  if (!key) return null
  loading ??= loadStripe(key)
  return loading
}
