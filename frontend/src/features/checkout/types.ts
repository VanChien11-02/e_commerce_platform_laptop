export type { PlaceOrderInput } from '../../shared/mock/mockStore'
export type { Order, PaymentMethod } from '../../shared/mock/types'
export type { DeliveryMethod, DeliverySnapshot } from '../../shared/mock/types'
import type { DeliveryMethod, DeliverySnapshot, PaymentMethod } from '../../shared/mock/types'

export interface CheckoutQuoteItem {
  cartItemId: number; variantId: number; sku: string; productName: string; configuration: string
  warrantyMonths: number; quantity: number; unitPrice: number; lineTotal: number
}
export interface CheckoutQuote {
  /** Local monotonic request start; never sent to the server or reset on render. */
  requestStartedAt: number
  quoteId: string; expiresAt: string; delivery: DeliverySnapshot
  items: CheckoutQuoteItem[]; subtotal: number; discountAmount: number; shippingFee: number; totalDue: number
  voucherCode: string | null; serverNow: string; availablePaymentMethods: PaymentMethod[]
}
export interface ExpectedQuote {
  items: Pick<CheckoutQuoteItem, 'cartItemId' | 'variantId' | 'quantity' | 'unitPrice'>[]
  discountAmount: number; totalDue: number; shippingFee: number
}
export interface CheckoutOrderInput {
  quoteId: string; deliveryMethod: DeliveryMethod
  requestKey: string; cartItemIds: number[]; recipientName: string; recipientPhone: string
  shippingAddress: string; paymentMethod: PaymentMethod; voucherCode: string | null; expectedQuote: ExpectedQuote
}
export interface DeliveryContext { deliveryMethod: DeliveryMethod; shippingAddress: string }
export interface DeliverySettings {
  originAddress: string; provider: string; policyVersion: string; quoteTtlSeconds: number
  destinations: {code: string; label: string; address: string}[]
}
export interface DeliveryOption {
  method: DeliveryMethod; label: string; available: boolean; fee: number | null
  distanceMeters: number | null; etaLabel: string; reason: string | null
}
export interface DeliveryOptions { shippingAddress: string; provider: string; policyVersion: string; options: DeliveryOption[] }
