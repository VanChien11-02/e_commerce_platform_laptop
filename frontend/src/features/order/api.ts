import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import { computeWarrantyStatus } from '../../shared/utils/format'
import { getVnNow } from '../../shared/utils/vnClock'
import type { Order, OrderStatus, PaymentMethod } from './types'

export interface WarrantyItem {
  orderItemId: number
  orderId: number
  orderCode: string
  variantId: number
  sku: string
  productName: string
  configuration: string
  quantity: number
  warrantyMonths: number
  startsOn: string
  expiresOn: string
  active: boolean
}

export async function fetchMyOrders(userId: number, status?: OrderStatus): Promise<Order[]> {
  if (isModuleMockEnabled('order')) {
    const mine = mockStore.listOrders(userId).filter(o => o.userId === userId)
    return status ? mine.filter(o => o.status === status) : mine
  }
  const res = await httpClient.get<Order[]>('/orders', { params: status ? { status } : undefined })
  return res.data
}

export async function fetchOrderById(orderId: number, actorId: number): Promise<Order> {
  if (isModuleMockEnabled('order')) {
    return mockStore.getOrderById(orderId, actorId)
  }
  const res = await httpClient.get<Order>(`/orders/${orderId}`)
  return res.data
}

export async function fetchAdminOrders(filters?: {
  status?: OrderStatus
  paymentMethod?: PaymentMethod
  keyword?: string
}): Promise<Order[]> {
  if (isModuleMockEnabled('order')) {
    const all = [...mockStore.getState().orders]
    return all.filter(o => {
      if (filters?.status && o.status !== filters.status) return false
      if (filters?.paymentMethod && o.paymentMethod !== filters.paymentMethod) return false
      if (filters?.keyword?.trim()) {
        const q = filters.keyword.trim().toLowerCase()
        return (
          o.orderCode.toLowerCase().includes(q) ||
          o.recipientPhone.toLowerCase().includes(q) ||
          o.recipientName.toLowerCase().includes(q) ||
          o.items.some(i => i.sku.toLowerCase().includes(q))
        )
      }
      return true
    })
  }
  const res = await httpClient.get<Order[]>('/admin/orders', { params: filters })
  return res.data
}

export async function fetchOrderWarranties(orderId: number, actorId: number): Promise<WarrantyItem[]> {
  if (isModuleMockEnabled('order')) {
    const order = mockStore.getOrderById(orderId, actorId)
    if (order.status !== 'DELIVERED' || !order.deliveredAt) return []
    const now = getVnNow()
    const startsOn = order.deliveredAt.slice(0, 10)
    return order.items.map(item => {
      const w = computeWarrantyStatus(order.deliveredAt!, item.warrantyMonths, now)
      return {
        orderItemId: item.id,
        orderId: order.id,
        orderCode: order.orderCode,
        variantId: item.variantId,
        sku: item.sku,
        productName: item.productName,
        configuration: item.configuration,
        quantity: item.quantity,
        warrantyMonths: item.warrantyMonths,
        startsOn,
        expiresOn: w.expiresAt.slice(0, 10),
        active: w.active,
      }
    })
  }
  const res = await httpClient.get<WarrantyItem[]>(`/orders/${orderId}/warranties`)
  return res.data
}

export async function cancelOrderAction(orderId: number, actorId: number, reason: string): Promise<Order> {
  if (isModuleMockEnabled('order')) {
    return mockStore.cancelOrder(orderId, actorId, reason)
  }
  const res = await httpClient.post<Order>(`/orders/${orderId}/cancel`, { reason })
  return res.data
}

export async function cancelAdminOrderAction(orderId: number, adminId: number, reason: string): Promise<Order> {
  if (isModuleMockEnabled('order')) {
    return mockStore.cancelOrder(orderId, adminId, reason)
  }
  const res = await httpClient.post<Order>(`/admin/orders/${orderId}/cancel`, { reason })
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
