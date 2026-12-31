import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient, normalizeApiError } from '../../shared/api/httpClient'
import { mockStore, type PlaceOrderInput } from '../../shared/mock/mockStore'
import type { Order, CheckoutOrderInput, CheckoutQuote } from './types'

export async function submitCheckoutOrder(input: PlaceOrderInput): Promise<Order> {
  if (isModuleMockEnabled('checkout')) {
    return mockStore.placeOrder(input)
  }
  throw new Error('Vui lòng sử dụng checkout thật với báo giá từ máy chủ.')
}

export async function previewCheckout(cartItemIds: number[], voucherCode?: string | null): Promise<CheckoutQuote> {
  const res = await httpClient.post<CheckoutQuote>('/checkout/preview', {
    cartItemIds: [...cartItemIds], voucherCode: voucherCode?.trim().toUpperCase() || null,
  })
  return res.data
}
export async function placeCheckoutOrder(input: CheckoutOrderInput): Promise<Order> {
  const res = await httpClient.post<Order>('/checkout/orders', {
    requestKey: input.requestKey, cartItemIds: [...input.cartItemIds], recipientName: input.recipientName,
    recipientPhone: input.recipientPhone, shippingAddress: input.shippingAddress, paymentMethod: input.paymentMethod,
    voucherCode: input.voucherCode, expectedQuote: {
      items: input.expectedQuote.items.map(({ cartItemId, variantId, quantity, unitPrice }) => ({ cartItemId, variantId, quantity, unitPrice })),
      discountAmount: input.expectedQuote.discountAmount, totalDue: input.expectedQuote.totalDue,
    },
  })
  return res.data
}
export async function findCheckoutOrder(requestKey: string): Promise<Order | null> {
  try { return (await httpClient.get<Order>(`/checkout/orders/by-request-key/${encodeURIComponent(requestKey)}`)).data }
  catch (failure) {
    const error = normalizeApiError(failure)
    if (error.status === 404 && error.code === 'CHECKOUT_ATTEMPT_NOT_FOUND') return null
    throw failure
  }
}
