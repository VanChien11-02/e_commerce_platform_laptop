import type { CartLineView } from './types'

export function summarizeCart(lines: CartLineView[]) {
  let subtotal: number | null = 0
  for (const line of lines) {
    if (subtotal === null) continue
    subtotal = line.lineTotal === null || !Number.isSafeInteger(line.lineTotal)
      || line.lineTotal > Number.MAX_SAFE_INTEGER - subtotal ? null : subtotal + line.lineTotal
  }
  return {
    subtotal, itemCount: lines.reduce((sum, line) => sum + line.quantity, 0), hasPriceIssue: subtotal === null,
    hasStockIssue: lines.some(line => !line.active || line.quantity > line.availableQty || line.availableQty <= 0),
  }
}
