import { formatDateTime, formatPrice } from '../../utils/formatters'

export default function CurrentPrice({ price, updatedAt }: { price: number; updatedAt: string }) {
  return (
    <div className="price-current" aria-live="polite">
      <span className="detail-stat-label">Precio actual</span>
      <span className="price-current-value" data-testid="current-price">{formatPrice(price)}</span>
      <span className="field-hint">Última actualización: {formatDateTime(updatedAt)}</span>
    </div>
  )
}
