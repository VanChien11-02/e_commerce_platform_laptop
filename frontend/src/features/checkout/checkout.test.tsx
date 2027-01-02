import { afterEach, expect, it, vi } from 'vitest'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { CheckoutPage } from './pages/CheckoutPage'
import { CheckoutItems } from './components/CheckoutItems'
import { httpClient, AppApiError } from '../../shared/api/httpClient'
import { RequireCustomer } from '../../shared/auth/RouteGuards'
import { canOpenCheckout, canOpenOrders } from '../cart/cartAccess'
import { previewCheckout, placeCheckoutOrder, findCheckoutOrder } from './api'
import { readAttempt, saveAttempt, clearAttempt } from './checkoutAttempt'
import { expectedQuote, isCheckoutEligible } from './checkoutModel'
import type { CheckoutQuote, CheckoutOrderInput } from './types'
vi.mock('../../shared/auth/AuthContext', () => ({ useAuth: () => ({ user: { id: 901, role: 'CUSTOMER', fullName: 'An', phone: '0901234567', address: '' }, role: 'CUSTOMER', initializing: false, switchDemoAccount: () => {} }) }))
afterEach(() => { vi.unstubAllEnvs(); vi.restoreAllMocks() })
const quote: CheckoutQuote = { requestStartedAt:0,quoteId:'b94d6167-0d37-4a2c-8b4b-7b3a11a60131',expiresAt:'2027-01-01T00:05:00Z',delivery:{quoteId:'b94d6167-0d37-4a2c-8b4b-7b3a11a60131',method:'PICKUP',provider:'STORE',originAddress:'Store',destinationAddress:'Store',distanceMeters:null,fee:0,etaLabel:'Sau xác nhận',policyVersion:'v1'},items: [{ cartItemId: 7, variantId: 12, sku: 'A', productName: 'Laptop', configuration: '16GB', warrantyMonths: 24, quantity: 2, unitPrice: 20000000, lineTotal: 40000000 }], subtotal: 40000000, discountAmount: 1000000, shippingFee: 0, totalDue: 39000000, voucherCode: 'SALE', serverNow: '2027-01-01T00:00:00Z', availablePaymentMethods: ['COD'] }

it('sends only selected IDs and allowed fields, with server quote confirmation and UUID', async () => {
  const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: quote } as never)
  await previewCheckout([7], ' sale ',{deliveryMethod:'PICKUP',shippingAddress:'Store'})
  expect(post).toHaveBeenLastCalledWith('/checkout/preview', { cartItemIds: [7], voucherCode: 'SALE',deliveryMethod:'PICKUP',shippingAddress:'Store' },{signal:undefined})
  const input = { requestKey: 'b94d6167-0d37-4a2c-8b4b-7b3a11a60131',quoteId:quote.quoteId,deliveryMethod:'PICKUP', cartItemIds: [7], recipientName: 'An', recipientPhone: '0901234567', shippingAddress: 'Store', paymentMethod: 'COD', voucherCode: 'SALE', expectedQuote: expectedQuote(quote), userId: 999, discount: 10000000 } as CheckoutOrderInput
  await placeCheckoutOrder(input)
  const payload = post.mock.calls.at(-1)![1] as Record<string, unknown>
  expect(payload).not.toHaveProperty('userId'); expect(payload).not.toHaveProperty('discount')
  expect(payload).toMatchObject({ requestKey: input.requestKey, cartItemIds: [7], expectedQuote: { items: [{ cartItemId: 7, variantId: 12, quantity: 2, unitPrice: 20000000 }], discountAmount: 1000000, totalDue: 39000000 } })
  expect((payload.expectedQuote as Record<string, unknown>)).not.toHaveProperty('subtotal')
})
it('treats only the specific not-created response as an absent attempt', async () => {
  const get = vi.spyOn(httpClient, 'get').mockRejectedValue(new AppApiError({ status: 404, code: 'CHECKOUT_ATTEMPT_NOT_FOUND', message: 'None' }))
  expect(await findCheckoutOrder('key')).toBeNull()
  get.mockRejectedValue(new AppApiError({ status: 404, code: 'HTTP_404', message: 'Missing endpoint' }))
  await expect(findCheckoutOrder('key')).rejects.toThrow('Missing endpoint')
  get.mockRejectedValue(new Error('offline')); await expect(findCheckoutOrder('key')).rejects.toThrow('offline')
})
it('preserves only an owner-scoped UUID through reload and removes only that owner on success', () => {
  const map = new Map<string, string>(); const storage = { getItem: (k: string) => map.get(k) ?? null, setItem: (k: string, v: string) => { map.set(k,v) }, removeItem: (k: string) => { map.delete(k) } }
  const id = 'b94d6167-0d37-4a2c-8b4b-7b3a11a60131'
  saveAttempt(1,id,storage); expect(readAttempt(1,storage)).toBe(id); expect(readAttempt(2,storage)).toBeNull()
  saveAttempt(2,id,storage); clearAttempt(1,storage); expect(readAttempt(1,storage)).toBeNull(); expect(readAttempt(2,storage)).toBe(id)
  expect([...map.values()]).toEqual([id]); expect(() => saveAttempt(1,'req-123',storage)).toThrow()
})
it.each([
  ['', true, true], ['auth,user,cart', false, false], ['checkout', false, false],
  ['auth,user,cart,voucher,checkout,order', true, true], ['auth,user,cart,checkout,order', false, true],
])('gates checkout/order consistently for %s', (modules, checkout, orders) => {
  vi.stubEnv('VITE_USE_MOCK', 'true'); vi.stubEnv('VITE_REAL_MODULES', modules)
  expect(canOpenCheckout()).toBe(checkout); expect(canOpenOrders()).toBe(orders)
  const html = renderToStaticMarkup(<MemoryRouter><RequireCustomer feature="checkout"><p>Checkout content</p></RequireCustomer></MemoryRouter>)
  expect(html.includes('Checkout content')).toBe(checkout)
})
it('permits only available, active and safely priced cart lines to be selected', () => {
  const line = { id: 1, quantity: 2, availableQty: 3, active: true, unitPrice: 20000000, lineTotal: 40000000 }
  expect(isCheckoutEligible(line)).toBe(true)
  expect(isCheckoutEligible({ ...line, lineTotal: null })).toBe(false)
  expect(isCheckoutEligible({ ...line, availableQty: 1 })).toBe(false)
  expect(isCheckoutEligible({ ...line, active: false })).toBe(false)
})
it('renders real selection and COD checkout instead of the demo store when real checkout is enabled', () => {
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,cart,voucher,checkout,order')
  const html = renderToStaticMarkup(<QueryClientProvider client={new QueryClient()}><MemoryRouter><CheckoutPage /></MemoryRouter></QueryClientProvider>)
  expect(html).toContain('Chọn sản phẩm')
  expect(html).toContain('Thanh toán khi nhận hàng (COD)')
  expect(html).toMatch(/disabled=""[^>]*aria-label="Chuyển khoản QR"/)
})
it('shows the authoritative quote quantity, configuration, warranty and line price that will be ordered', () => {
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,cart,voucher,checkout,order')
  const rows=[{ id: 7, variantId: 12, productId: 1, productName: 'Laptop cũ', slug: 'laptop', sku: 'A', configuration: '16GB cũ', warrantyMonths: 24, quantity: 1, unitPrice: 20000000, lineTotal: 20000000, availableQty: 10, active: true, coverImage: '' }]
  const current={ ...quote, subtotal: 42000000, totalDue: 42000000, discountAmount: 0, voucherCode: null,items: [{ ...quote.items[0], productName: 'Laptop hiện tại', configuration: '32GB hiện tại', quantity: 2, unitPrice: 21000000, lineTotal: 42000000, warrantyMonths: 36 }] }
  const html=renderToStaticMarkup(<CheckoutItems lines={rows} selectedIds={[7]} busy={false} quote={current} onToggle={()=>{}}/>)
  expect(html).toContain('Số lượng: 2')
  expect(html).toContain('Bảo hành 36 tháng')
  expect(html).toContain('32GB hiện tại')
  expect(html).not.toContain('20.000.000')
  expect(html).not.toContain('Laptop cũ')
})
