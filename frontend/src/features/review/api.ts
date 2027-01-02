import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import type { PublicReview, Review } from './types'

export interface ProductReviewSummary {
  productId: number
  reviewCount: number
  averageRating: number | null
  ratingCounts: Record<number, number>
}

export async function fetchProductReviews(productId: number): Promise<PublicReview[]> {
  if (isModuleMockEnabled('review')) {
    return mockStore.listReviewsByProduct(productId).map(r => ({
      id: r.id,
      userName: r.userName,
      sku: r.sku,
      rating: r.rating,
      body: r.body,
      createdAt: r.createdAt,
    }))
  }
  const res = await httpClient.get<PublicReview[]>(`/products/${productId}/reviews`)
  return res.data
}

export async function fetchProductReviewSummary(productId: number): Promise<ProductReviewSummary> {
  if (isModuleMockEnabled('review')) {
    const reviews = mockStore.listReviewsByProduct(productId)
    const ratingCounts: Record<number, number> = { 5: 0, 4: 0, 3: 0, 2: 0, 1: 0 }
    for (const r of reviews) {
      ratingCounts[r.rating] = (ratingCounts[r.rating] ?? 0) + 1
    }
    const averageRating =
      reviews.length > 0 ? Number((reviews.reduce((s, r) => s + r.rating, 0) / reviews.length).toFixed(1)) : null
    return { productId, reviewCount: reviews.length, averageRating, ratingCounts }
  }
  const res = await httpClient.get<ProductReviewSummary>(`/products/${productId}/reviews/summary`)
  return res.data
}

export async function fetchOrderReviews(orderId: number, actorId: number): Promise<Review[]> {
  if (isModuleMockEnabled('review')) {
    mockStore.getOrderById(orderId, actorId)
    return mockStore.getState().reviews.filter(r => r.orderId === orderId)
  }
  const res = await httpClient.get<Review[]>(`/orders/${orderId}/reviews`)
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

export async function fetchAdminReviews(filters?: { productId?: number; visible?: boolean }): Promise<Review[]> {
  if (isModuleMockEnabled('review')) {
    return mockStore
      .getState()
      .reviews.filter(r => {
        if (filters?.productId !== undefined && r.productId !== filters.productId) return false
        if (filters?.visible !== undefined && r.visible !== filters.visible) return false
        return true
      })
      .sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())
  }
  const params: Record<string, string | number | boolean> = {}
  if (filters?.productId !== undefined) params.productId = filters.productId
  if (filters?.visible !== undefined) params.visible = filters.visible
  const res = await httpClient.get<Review[]>('/admin/reviews', {
    params: Object.keys(params).length > 0 ? params : undefined,
  })
  return res.data
}

export async function updateReviewVisibilityAction(reviewId: number, visible: boolean): Promise<Review> {
  if (isModuleMockEnabled('review')) {
    const review = mockStore.getState().reviews.find(r => r.id === reviewId)
    if (!review) {
      throw new Error('Không tìm thấy đánh giá.')
    }
    review.visible = visible
    return review
  }
  const res = await httpClient.patch<Review>(`/admin/reviews/${reviewId}/visibility`, { visible })
  return res.data
}
