import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import type { Order } from './types'

export async function cancelOrderAction(orderId: number, actorId: number, reason: string): Promise<Order> {
  if (isModuleMockEnabled('order')) {
    return mockStore.cancelOrder(orderId, actorId, reason)
  }
  const res = await httpClient.post<Order>(`/orders/${orderId}/cancel`, { reason })
  return res.data
}

export async function confirmCodOrderAction(orderId: number, adminId: number): Promise<Order> {
  if (isModuleMockEnabled('order')) {
    return mockStore.confirmCodOrder(orderId, adminId)
  }
  const res = await httpClient.post<Order>(`/admin/orders/${orderId}/confirm`)
  return res.data
}

export async function shipOrderAction(orderId: number, adminId: number, trackingCode?: string): Promise<Order> {
  if (isModuleMockEnabled('order')) {
    return mockStore.shipOrder(orderId, adminId, trackingCode)
  }
  const res = await httpClient.post<Order>(`/admin/orders/${orderId}/ship`, { trackingCode })
  return res.data
}

export async function deliverOrderAction(orderId: number, adminId: number): Promise<Order> {
  if (isModuleMockEnabled('order')) {
    return mockStore.deliverOrder(orderId, adminId)
  }
  const res = await httpClient.post<Order>(`/admin/orders/${orderId}/deliver`)
  return res.data
}

export async function markReturningOrderAction(orderId: number, adminId: number, reason: string): Promise<Order> {
  if (isModuleMockEnabled('order')) {
    return mockStore.markOrderReturning(orderId, adminId, reason)
  }
  const res = await httpClient.post<Order>(`/admin/orders/${orderId}/returning`, { reason })
  return res.data
}

export async function completeReturnOrderAction(
  orderId: number,
  adminId: number,
  lines: Array<{ variantId: number; goodQty: number; damagedQty: number; note?: string }>,
): Promise<Order> {
  if (isModuleMockEnabled('order')) {
    return mockStore.completeOrderReturn(orderId, adminId, lines)
  }
  const res = await httpClient.post<Order>(`/admin/orders/${orderId}/returned`, { lines })
  return res.data
}
