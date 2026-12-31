import { expect, it } from 'vitest'
import { summarizeCart } from './cartSummary'
import type { CartLineView } from './types'

const line: CartLineView = {
  id: 1, variantId: 1, productId: 1, productName: 'Laptop', slug: 'laptop', sku: 'SKU', configuration: '16GB',
  warrantyMonths: 24, quantity: 1, availableQty: 10, active: true, coverImage: '',
  unitPrice: 4503599627370496, lineTotal: 4503599627370496,
}
it('does not display a rounded aggregate when individually safe prices exceed the total limit', () => {
  expect(summarizeCart([line, { ...line, id: 2 }])).toMatchObject({ subtotal: null, hasPriceIssue: true, itemCount: 2 })
})
it('keeps item counts and stock warnings when repriced monetary fields are unavailable', () => {
  expect(summarizeCart([{ ...line, quantity: 3, unitPrice: null, lineTotal: null, availableQty: 1 }]))
    .toMatchObject({ subtotal: null, hasPriceIssue: true, hasStockIssue: true, itemCount: 3 })
})
it('sums normal cart values exactly', () => {
  expect(summarizeCart([{ ...line, unitPrice: 20000000, lineTotal: 40000000, quantity: 2 }]))
    .toMatchObject({ subtotal: 40000000, hasPriceIssue: false, hasStockIssue: false, itemCount: 2 })
})
