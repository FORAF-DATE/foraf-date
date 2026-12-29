import { useEffect, useState, type ReactNode } from 'react'
import { FormError, Loading } from '../components/ui/Feedback'
import PriceForm from '../components/ui/PriceForm'
import { usePriceForm } from '../hooks/usePriceForm'
import { useStandardPrice } from '../hooks/useStandardPrice'
import { getStandardPrice } from '../services/catalogService'
import { canReadCatalog } from '../utils/roles'

/** Whoever keeps the price has to set it before doing anything else. */
export default function PriceGate({ role, children }: { role: string; children: ReactNode }) {
  return canReadCatalog(role) ? <PriceCheck>{children}</PriceCheck> : children
}

// Reads the price once and stays silent about failures: this runs behind every page, so it must neither stop the clinic
// when the catalog does not answer nor take over how a closed session is reported.
function PriceCheck({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<'checking' | 'missing' | 'done'>('checking')

  useEffect(() => {
    let active = true
    getStandardPrice()
      .then((price) => { if (active) setStatus(price.price === 0 ? 'missing' : 'done') })
      .catch(() => { if (active) setStatus('done') })
    return () => { active = false }
  }, [])

  if (status === 'checking') return <Loading />
  return status === 'missing' ? <RequiredPrice onSet={() => setStatus('done')}>{children}</RequiredPrice> : children
}

function RequiredPrice({ onSet, children }: { onSet: () => void; children: ReactNode }) {
  const { state, update } = useStandardPrice()
  const form = usePriceForm((price) => {
    update(() => price)
    onSet()
  })

  if (state.status === 'loading') return <Loading />
  if (state.status !== 'ready' || state.data.price !== 0) return children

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
