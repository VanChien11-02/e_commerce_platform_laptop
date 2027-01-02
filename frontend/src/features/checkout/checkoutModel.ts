import type { CartLineView } from '../cart/types'
import type { CheckoutQuote, ExpectedQuote } from './types'

export function expectedQuote(quote: CheckoutQuote): ExpectedQuote {
  return { items: quote.items.map(({ cartItemId, variantId, quantity, unitPrice }) => ({ cartItemId, variantId, quantity, unitPrice })),
    discountAmount: quote.discountAmount, totalDue: quote.totalDue, shippingFee: quote.shippingFee }
}
export function isCheckoutEligible(line: Pick<CartLineView, 'active' | 'quantity' | 'availableQty' | 'unitPrice' | 'lineTotal'>): boolean {
  return line.active && line.availableQty >= line.quantity && line.unitPrice !== null && line.unitPrice > 0
    && Number.isSafeInteger(line.unitPrice) && line.lineTotal !== null && Number.isSafeInteger(line.lineTotal) && line.lineTotal > 0
}
