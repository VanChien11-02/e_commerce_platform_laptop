import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import axios, { type AxiosRequestConfig } from 'axios'
import { afterEach, expect, it, vi } from 'vitest'
import { httpClient } from '../../shared/api/httpClient'
import { BrowserSession } from '../../shared/auth/session'
import { mockStore } from '../../shared/mock/mockStore'
import {
  cancelAdminOrderAction,
  cancelOrderAction,
  completeReturnOrderAction,
  confirmCodOrderAction,
  deliverOrderAction,
  fetchAdminOrderById,
  fetchAdminOrders,
  fetchMyOrders,
  fetchOrderById,
  fetchOrderWarranties,
  markReturningOrderAction,
  shipOrderAction,
} from './api'
import {
  createOrderItemReview,
  fetchOrderReviews,
  fetchProductReviews,
  fetchProductReviewSummary,
  updateReviewVisibilityAction,
} from '../review/api'

afterEach(() => {
  vi.unstubAllEnvs()
  vi.restoreAllMocks()
})

it('routes customer and admin order endpoints accurately in real API mode', async () => {
  vi.stubEnv('VITE_REAL_MODULES', 'order')
  const get = vi.spyOn(httpClient, 'get').mockResolvedValue({ data: [] } as never)
  const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: {} } as never)

  await fetchMyOrders(10)
  await fetchMyOrders(10, 'PENDING')
  await fetchOrderById(42, 10)
  await fetchOrderWarranties(42, 10)
  await fetchAdminOrders({ status: 'CONFIRMED', keyword: '  A32  ' })
  await fetchAdminOrders({ keyword: '   ' })
  await fetchAdminOrderById(42)

  await cancelOrderAction(42, 10, 'Khách đổi ý')
  await cancelAdminOrderAction(42, 3, 'Admin hủy theo yêu cầu')
  await confirmCodOrderAction(42, 3)
  await shipOrderAction(42, 3, 'VN-42')
  await deliverOrderAction(42, 3)
  await markReturningOrderAction(42, 3, 'Khách không nhận')
  await completeReturnOrderAction(42, 3, [{ variantId: 2, goodQty: 1, damagedQty: 0, note: '' }])

  expect(get).toHaveBeenNthCalledWith(1, '/orders', { params: undefined })
  expect(get).toHaveBeenNthCalledWith(2, '/orders', { params: { status: 'PENDING' } })
  expect(get).toHaveBeenNthCalledWith(3, '/orders/42')
  expect(get).toHaveBeenNthCalledWith(4, '/orders/42/warranties')
  expect(get).toHaveBeenNthCalledWith(5, '/admin/orders', { params: { status: 'CONFIRMED', keyword: 'A32' } })
  expect(get).toHaveBeenNthCalledWith(6, '/admin/orders', { params: undefined })
  expect(get).toHaveBeenNthCalledWith(7, '/admin/orders/42')

  expect(post).toHaveBeenNthCalledWith(1, '/orders/42/cancel', { reason: 'Khách đổi ý' })
  expect(post).toHaveBeenNthCalledWith(2, '/admin/orders/42/cancel', { reason: 'Admin hủy theo yêu cầu' })
  expect(post).toHaveBeenNthCalledWith(3, '/admin/orders/42/confirm')
  expect(post).toHaveBeenNthCalledWith(4, '/admin/orders/42/ship', { trackingCode: 'VN-42' })
  expect(post).toHaveBeenNthCalledWith(5, '/admin/orders/42/deliver')
  expect(post).toHaveBeenNthCalledWith(6, '/admin/orders/42/returning', { reason: 'Khách không nhận' })
  expect(post).toHaveBeenNthCalledWith(7, '/admin/orders/42/returned', {
    lines: [{ variantId: 2, goodQty: 1, damagedQty: 0, note: '' }],
  })
})

it('routes public and authenticated review endpoints accurately in real API mode', async () => {
  vi.stubEnv('VITE_REAL_MODULES', 'review')
  const get = vi.spyOn(httpClient, 'get').mockResolvedValue({ data: [] } as never)
  const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: {} } as never)
  const patch = vi.spyOn(httpClient, 'patch').mockResolvedValue({ data: {} } as never)

  await fetchProductReviews(7)
  await fetchProductReviewSummary(7)
  await fetchOrderReviews(42, 10)
  await createOrderItemReview(10, 42, 100, 5, 'Máy chạy mát')
  await updateReviewVisibilityAction(55, false)

  expect(get).toHaveBeenNthCalledWith(1, '/products/7/reviews')
  expect(get).toHaveBeenNthCalledWith(2, '/products/7/reviews/summary')
  expect(get).toHaveBeenNthCalledWith(3, '/orders/42/reviews')
  expect(post).toHaveBeenCalledWith('/orders/42/reviews', { orderItemId: 100, rating: 5, body: 'Máy chạy mát' })
  expect(patch).toHaveBeenCalledWith('/admin/reviews/55/visibility', { visible: false })
})

it('bootstraps CSRF before admin cancel POST while allowing anonymous public review GET', async () => {
  const calls: Array<{ method?: string; url?: string; auth?: unknown }> = []
  const api = axios.create({ baseURL: '/api/v1' })
  api.request = vi.fn(async (config: AxiosRequestConfig) => {
    calls.push({ method: config.method, url: config.url, auth: config.headers?.Authorization })
    if (config.url === '/auth/login') {
      return {
        data: {
          accessToken: 'admin-jwt-token',
          user: { id: 3, email: 'admin@demo.vn', fullName: 'Admin', phone: null, address: null, role: 'ADMIN', createdAt: '2026-12-26T00:00:00Z' },
        },
      }
    }
    return { data: {} }
  }) as typeof api.request

  const testSession = new BrowserSession(api)
  await testSession.request({ method: 'get', url: '/products/7/reviews' })
  await testSession.request({ method: 'get', url: '/products/7/reviews/summary' })
  expect(calls).toEqual([
    { method: 'get', url: '/products/7/reviews', auth: undefined },
    { method: 'get', url: '/products/7/reviews/summary', auth: undefined },
  ])

  calls.length = 0
  await testSession.signIn('login', { email: 'admin@demo.vn', password: 'secret' })
  await testSession.request({ method: 'post', url: '/admin/orders/42/cancel', data: { reason: 'Hủy bởi admin' } })
  expect(calls[0]).toEqual({ method: undefined, url: '/health', auth: undefined })
  expect(calls[1]).toEqual({ method: 'post', url: '/auth/login', auth: undefined })
  expect(calls[2]).toEqual({ method: 'post', url: '/admin/orders/42/cancel', auth: 'Bearer admin-jwt-token' })
})

it('preserves mockStore parity for order and review reads/writes when mock mode is active', async () => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', '')
  mockStore.reset()

  const customerOrders = await fetchMyOrders(1)
  expect(customerOrders.length).toBeGreaterThan(0)
  const firstOrder = await fetchOrderById(customerOrders[0].id, 1)
  expect(firstOrder.id).toBe(customerOrders[0].id)

  const adminOrders = await fetchAdminOrders()
  expect(adminOrders.length).toBeGreaterThan(0)
  const adminDetail = await fetchAdminOrderById(adminOrders[0].id)
  expect(adminDetail.id).toBe(adminOrders[0].id)

  const pendingOrder = adminOrders.find(o => o.status === 'PENDING')
  expect(pendingOrder).toBeDefined()
  const cancelled = await cancelAdminOrderAction(pendingOrder!.id, 3, 'Admin hủy thử nghiệm')
  expect(cancelled.status).toBe('CANCELLED')

  const productReviews = await fetchProductReviews(1)
  const summary = await fetchProductReviewSummary(1)
  expect(summary.reviewCount).toBe(productReviews.length)
  if (productReviews.length > 0) {
    expect(productReviews[0]).not.toHaveProperty('userId')
    expect(productReviews[0]).not.toHaveProperty('orderId')
    expect(productReviews[0]).not.toHaveProperty('orderItemId')
    expect(productReviews[0]).not.toHaveProperty('visible')
  }
})

it('Order and Review pages read via feature API modules instead of mockStore and Admin uses cancelAdminOrderAction', () => {
  const featurePages = [
    resolve(import.meta.dirname, 'pages/OrdersPage.tsx'),
    resolve(import.meta.dirname, 'pages/OrderDetailPage.tsx'),
    resolve(import.meta.dirname, 'pages/AdminOrdersPage.tsx'),
    resolve(import.meta.dirname, '../review/pages/ReviewPage.tsx'),
    resolve(import.meta.dirname, '../review/components/ProductReviewsSection.tsx'),
  ]
  for (const file of featurePages) {
    const source = readFileSync(file, 'utf8')
    expect(source, `${file} should not import mockStore directly`).not.toContain('mockStore')
  }

  const adminOrdersSource = readFileSync(resolve(import.meta.dirname, 'pages/AdminOrdersPage.tsx'), 'utf8')
  expect(adminOrdersSource).toContain('cancelAdminOrderAction(')
  expect(adminOrdersSource).not.toContain('cancelOrderAction')
  expect(adminOrdersSource).toContain("'RETURNED'")
  expect(adminOrdersSource).toContain('OrderMoneyBreakdown')

  const ordersSource = readFileSync(resolve(import.meta.dirname, 'pages/OrdersPage.tsx'), 'utf8')
  expect(ordersSource).toContain("value: 'RETURNING'")
  expect(ordersSource).toContain("value: 'RETURNED'")

  const customerDetailSource = readFileSync(resolve(import.meta.dirname, 'pages/OrderDetailPage.tsx'), 'utf8')
  expect(customerDetailSource).toContain('cancelOrderAction(')
  expect(customerDetailSource).not.toContain('cancelAdminOrderAction')
  expect(customerDetailSource).toContain('OrderMoneyBreakdown')
})
