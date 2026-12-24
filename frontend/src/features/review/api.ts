import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import type { Review } from './types'

export async function fetchProductReviews(productId: number): Promise<Review[]> {
  if (isModuleMockEnabled('review')) {
    return mockStore.listReviewsByProduct(productId)
  }
  const res = await httpClient.get<Review[]>(`/products/${productId}/reviews`)
  return res.data
}

export async function createOrderItemReview(
  userId: number,
  orderId: number,
  orderItemId: number,
  rating: number,
  body: string,
): Promise<Review> {
  if (isModuleMockEnabled('review')) {
    return mockStore.submitReview(userId, orderId, orderItemId, rating, body)
  }
  const res = await httpClient.post<Review>(`/orders/${orderId}/reviews`, { orderItemId, rating, body })
  return res.data
}
