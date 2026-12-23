import CurrentPrice from '../../components/ui/CurrentPrice'
import { FormError, Loading, SuccessNotice } from '../../components/ui/Feedback'
import LoadError from '../../components/ui/LoadError'
import PriceForm from '../../components/ui/PriceForm'
import { usePriceForm } from '../../hooks/usePriceForm'
import { useStandardPrice } from '../../hooks/useStandardPrice'

/** The foundation charges one price for every service; administration and reception keep it up to date here. */
export default function PricePage() {
  const { state, reload, update } = useStandardPrice()
  const form = usePriceForm((price) => update(() => price))

  return (
    <section className="content-card content-card-narrow">
      <h1>Precio de los servicios</h1>
      <p className="subtitle">La fundación cobra el mismo precio estimado por todos los servicios. Al cambiarlo, se actualiza en todos.</p>

      {state.status === 'loading' && <Loading />}

      {state.status === 'error' && <LoadError message={state.message} onRetry={reload} />}

      {state.status === 'ready' && (
        <>
          <CurrentPrice price={state.data.price} updatedAt={state.data.updatedAt} />
          <SuccessNotice message={form.notice} />
          <FormError message={form.formError} />
          <PriceForm value={form.value} error={form.fieldError} saving={form.saving}
            onChange={form.type} onSubmit={form.submit} />
        </>
      )}
    </section>
  )
}
