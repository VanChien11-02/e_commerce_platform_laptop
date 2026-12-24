import { formatVnd } from '../utils/format'

export function MoneyText({ amount, className = '' }: { amount: number; className?: string }) {
  return <span className={`tabular-nums font-bold ${className}`}>{formatVnd(amount)}</span>
}
