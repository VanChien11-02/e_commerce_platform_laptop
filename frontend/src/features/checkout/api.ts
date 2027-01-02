import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient, normalizeApiError } from '../../shared/api/httpClient'
import { mockStore, type PlaceOrderInput } from '../../shared/mock/mockStore'
import type { Order, CheckoutOrderInput, CheckoutQuote, DeliveryContext, DeliveryOptions, DeliverySettings } from './types'

export async function submitCheckoutOrder(input: PlaceOrderInput): Promise<Order> {
  if (isModuleMockEnabled('checkout')) {
    return mockStore.placeOrder(input)
  }
  throw new Error('Vui lòng sử dụng checkout thật với báo giá từ máy chủ.')
}

export async function fetchDeliverySettings(): Promise<DeliverySettings> {
  return (await httpClient.get<DeliverySettings>('/checkout/delivery-settings')).data
}
export async function fetchDeliveryOptions(shippingAddress: string, signal?: AbortSignal): Promise<DeliveryOptions> {
  return (await httpClient.post<DeliveryOptions>('/checkout/delivery-options', { shippingAddress }, { signal })).data
}
export async function previewCheckout(cartItemIds: number[], voucherCode: string | null | undefined, context: DeliveryContext, signal?: AbortSignal): Promise<CheckoutQuote> {
  const requestStartedAt=performance.now()
  const res = await httpClient.post<Omit<CheckoutQuote,'requestStartedAt'>>('/checkout/preview', {
    cartItemIds: [...cartItemIds], voucherCode: voucherCode?.trim().toUpperCase() || null,
    deliveryMethod: context.deliveryMethod, shippingAddress: context.shippingAddress,
  }, { signal })
  return {...res.data,requestStartedAt}
}
export async function placeCheckoutOrder(input: CheckoutOrderInput): Promise<Order> {
  const res = await httpClient.post<Order>('/checkout/orders', {
    requestKey: input.requestKey, quoteId: input.quoteId, deliveryMethod: input.deliveryMethod, cartItemIds: [...input.cartItemIds], recipientName: input.recipientName,
    recipientPhone: input.recipientPhone, shippingAddress: input.shippingAddress, paymentMethod: input.paymentMethod,
    voucherCode: input.voucherCode, expectedQuote: {
      items: input.expectedQuote.items.map(({ cartItemId, variantId, quantity, unitPrice }) => ({ cartItemId, variantId, quantity, unitPrice })),
      discountAmount: input.expectedQuote.discountAmount, totalDue: input.expectedQuote.totalDue, shippingFee: input.expectedQuote.shippingFee,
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
