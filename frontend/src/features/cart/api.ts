import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { AppApiError, httpClient } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import type { CartLineView, CartProductChoice, CartVariantChoice } from './types'

export function cartQueryKey(userId: number | undefined, mockVersion: number) {
  return ['cart', userId, isModuleMockEnabled('cart') ? mockVersion : 'real'] as const
}

function requireQuantity(quantity: number) {
  if (!Number.isInteger(quantity) || quantity <= 0 || quantity > 2147483647) {
    throw new AppApiError({ status: 400, code: 'VALIDATION_ERROR', message: 'Số lượng phải là số nguyên dương.',
      fieldErrors: { quantity: 'Nhập số nguyên từ 1 đến 2147483647.' } })
  }
}

export async function fetchCart(userId: number): Promise<CartLineView[]> {
  if (isModuleMockEnabled('cart')) {
    return mockStore.getCart(userId).map(line => ({
      id: line.id, variantId: line.variantId, productId: line.product.id,
      productName: line.product.name, slug: line.product.slug, sku: line.variant.sku,
      configuration: line.configuration, warrantyMonths: line.variant.warrantyMonths,
      quantity: line.quantity, unitPrice: line.unitPrice, lineTotal: line.lineTotal,
      availableQty: line.availableQty, active: line.product.active && line.variant.active, coverImage: line.coverImage,
    }))
  }
  const res = await httpClient.get<CartLineView[]>('/cart')
  return res.data
}

export async function addCartItem(userId: number, variantId: number, quantity = 1): Promise<void> {
  requireQuantity(quantity)
  if (isModuleMockEnabled('cart')) { mockStore.addToCart(userId, variantId, quantity); return }
  await httpClient.post('/cart/items', { variantId, quantity })
}

export async function updateCartItemQty(userId: number, cartItemId: number, quantity: number): Promise<void> {
  requireQuantity(quantity)
  if (isModuleMockEnabled('cart')) {
    mockStore.updateCartQty(userId, cartItemId, quantity)
    return
  }
  await httpClient.patch(`/cart/items/${cartItemId}`, { quantity })
}

// Hộp chọn của giỏ thật dùng DTO catalog public, không đi qua adapter catalog còn mẫu.
export async function fetchCartProductChoices(): Promise<CartProductChoice[]> {
  const response = await httpClient.get<CartProductChoice[]>('/products')
  return response.data
}

export async function fetchCartVariantChoices(slug: string): Promise<CartVariantChoice[]> {
  const response = await httpClient.get<{ variants: CartVariantChoice[] }>(`/products/${encodeURIComponent(slug)}`)
  return response.data.variants
}

export async function deleteCartItem(userId: number, cartItemId: number): Promise<void> {
  if (isModuleMockEnabled('cart')) {
    mockStore.removeCartItem(userId, cartItemId)
    return
  }
  await httpClient.delete(`/cart/items/${cartItemId}`)
}
