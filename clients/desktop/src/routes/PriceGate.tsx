import type { ReactNode } from 'react'
import { FormError, Loading } from '../components/ui/Feedback'
import PriceForm from '../components/ui/PriceForm'
import { usePriceForm } from '../hooks/usePriceForm'
import { useStandardPrice } from '../hooks/useStandardPrice'
import { canReadCatalog } from '../utils/roles'

/** Whoever keeps the price has to set it before doing anything else. */
export default function PriceGate({ role, children }: { role: string; children: ReactNode }) {
  return canReadCatalog(role) ? <RequiredPrice>{children}</RequiredPrice> : children
}

function RequiredPrice({ children }: { children: ReactNode }) {
  const { state, update } = useStandardPrice()
  const form = usePriceForm((price) => update(() => price))

  if (state.status === 'loading') return <Loading />
  // A catalog that does not answer must not stop the clinic: each page reports its own errors.
  if (state.status !== 'ready' || state.data?.price !== 0) return children

  return (
    <section className="content-card content-card-narrow">
      <h1>Establece el precio de los servicios</h1>
      <p className="subtitle">Antes de continuar, define un precio mayor que 0.00. Sin precio no se puede cobrar ninguna cita.</p>
      <FormError message={form.formError} />
      <PriceForm value={form.value} error={form.fieldError} saving={form.saving}
        onChange={form.type} onSubmit={form.submit} />
    </section>
  )
}
