import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import type { CartLineView } from './types'

export async function fetchCart(userId: number): Promise<CartLineView[]> {
  if (isModuleMockEnabled('cart')) {
    return mockStore.getCart(userId)
  }
  // TV2 cập nhật endpoint khi nối backend /api/v1/cart
  const res = await httpClient.get<CartLineView[]>('/cart')
  return res.data
}

export async function updateCartItemQty(userId: number, cartItemId: number, quantity: number): Promise<void> {
  if (isModuleMockEnabled('cart')) {
    mockStore.updateCartQty(userId, cartItemId, quantity)
    return
  }
  await httpClient.patch(`/cart/items/${cartItemId}`, { quantity })
}

export async function deleteCartItem(userId: number, cartItemId: number): Promise<void> {
  if (isModuleMockEnabled('cart')) {
    mockStore.removeCartItem(userId, cartItemId)
    return
  }
  await httpClient.delete(`/cart/items/${cartItemId}`)
}
