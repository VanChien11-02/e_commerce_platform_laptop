import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { expect, it } from 'vitest'
import { CartItemRow } from './CartItemRow'
import { CartSummary } from './CartSummary'
import type { CartLineView } from '../types'

const line: CartLineView = {
  id: 1, variantId: 12, productId: 6, productName: 'Laptop thật', slug: 'laptop-that', sku: 'REAL16',
  configuration: '16 GB / 512 GB', warrantyMonths: 24, quantity: 3,
  unitPrice: 20000000, lineTotal: 60000000, availableQty: 1, active: true, coverImage: '/images/laptop.svg',
}
const row = (overrides: Partial<CartLineView> = {}, busy = false) => renderToStaticMarkup(
  <MemoryRouter><CartItemRow line={{ ...line, ...overrides }} busy={busy} onUpdateQty={() => {}} onRemove={() => {}} /></MemoryRouter>,
)

it('offers one-step reduction after stock drops and avoids a mock product destination', () => {
  const html = row()
  expect(html).toContain('Giảm còn 1 máy')
  expect(html).not.toContain('href="/products/')
  expect(html).toContain('Tồn đã thay đổi')
})

it('keeps discontinued products removable and locks controls while saving', () => {
  expect(row({ active: false })).toContain('Ngừng bán')
  expect(row({ active: false })).toContain('aria-label="Xóa REAL16 khỏi giỏ"')
  expect(row({}, true)).toMatch(/disabled=""[^>]*aria-label="Xóa REAL16 khỏi giỏ"/)
})

it('keeps repriced rows removable and offers reduction instead of showing an unsafe amount', () => {
  const html = row({ unitPrice: 4503599627370496, lineTotal: null, availableQty: 10 })
  expect(html).toContain('Cần kiểm tra lại giá')
  expect(html).toContain('Giảm còn 1 máy')
  expect(html).toContain('aria-label="Xóa REAL16 khỏi giỏ"')
})

it('does not offer a checkout link when the module configuration is incomplete', () => {
  const html = renderToStaticMarkup(<MemoryRouter><CartSummary itemCount={3} subtotal={60000000}
    hasStockIssue={false} checkoutEnabled={false} /></MemoryRouter>)
  expect(html).not.toContain('href="/checkout"')
  expect(html).toContain('Chưa thể đặt hàng lúc này')
})
