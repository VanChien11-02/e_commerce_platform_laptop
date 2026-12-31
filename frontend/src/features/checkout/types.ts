export type { PlaceOrderInput } from '../../shared/mock/mockStore'
export type { Order, PaymentMethod } from '../../shared/mock/types'

export interface CheckoutQuoteItem {
  cartItemId: number; variantId: number; sku: string; productName: string; configuration: string
  warrantyMonths: number; quantity: number; unitPrice: number; lineTotal: number
}
export interface CheckoutQuote {
  items: CheckoutQuoteItem[]; subtotal: number; discountAmount: number; shippingFee: number; totalDue: number
  voucherCode: string | null; serverNow: string; availablePaymentMethods: ['COD']
}
export interface ExpectedQuote {
  items: Pick<CheckoutQuoteItem, 'cartItemId' | 'variantId' | 'quantity' | 'unitPrice'>[]
  discountAmount: number; totalDue: number
}
export interface CheckoutOrderInput {
  requestKey: string; cartItemIds: number[]; recipientName: string; recipientPhone: string
  shippingAddress: string; paymentMethod: 'COD'; voucherCode: string | null; expectedQuote: ExpectedQuote
}
