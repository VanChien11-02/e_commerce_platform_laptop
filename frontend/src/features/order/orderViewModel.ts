import { computeWarrantyStatus, formatDateVN } from '../../shared/utils/format'
import { getVnNow } from '../../shared/utils/vnClock'
import type { Order, OrderItem } from './types'

export interface OrderClockOptions {
  useMockClock: boolean
  now?: Date
}

export interface ResolvedWarranty {
  startsOnLabel: string
  expiresOnLabel: string
  active: boolean
}

export function formatCalendarDateVN(dateOrIso: string): string {
  const dateOnly = /^(\d{4})-(\d{2})-(\d{2})$/.exec(dateOrIso.trim())
  if (dateOnly) {
    return `${dateOnly[3]}/${dateOnly[2]}/${dateOnly[1]}`
  }
  return formatDateVN(dateOrIso)
}

/**
 * Xác định khách hàng có được phép tự hủy đơn trên UI hay không.
 * - Chế độ mock: dùng đồng hồ demo `getVnNow()` để đồng bộ với DemoControlBar.
 * - Chế độ API thật: không dùng đồng hồ demo; kết hợp cờ `customerCancellable` từ backend
 *   và kiểm tra đầy đủ trạng thái `PENDING`, `UNPAID`, chưa `reportedAt` và thời gian thực `now < payBy`.
 */
export function canCustomerCancelOrder(order: Order, options: OrderClockOptions): boolean {
  if (order.status !== 'PENDING') {
    return false
  }
  if (!options.useMockClock && order.customerCancellable === false) {
    return false
  }
  if (order.paymentMethod === 'COD') {
    return true
  }
  if (order.paymentMethod === 'QR') {
    if (order.paymentStatus !== 'UNPAID') {
      return false
    }
    if (order.reportedAt) {
      return false
    }
    if (!order.payBy) {
      return false
    }
    const currentNow = options.now ?? (options.useMockClock ? getVnNow() : new Date())
    return currentNow.getTime() < new Date(order.payBy).getTime()
  }
  return false
}

/**
 * Xác định thông tin bảo hành hiển thị cho từng dòng đơn hàng.
 * - Chỉ đơn DELIVERED có `deliveredAt` mới phát sinh bảo hành.
 * - Chế độ API thật: ưu tiên đọc trực tiếp `warrantyStartsOn`, `warrantyExpiresOn`, `warrantyActive` do backend trả về.
 * - Chế độ mock: tự tính theo đồng hồ demo `getVnNow()`.
 */
export function resolveItemWarranty(
  order: Order,
  item: OrderItem,
  options: OrderClockOptions,
): ResolvedWarranty | null {
  if (order.status !== 'DELIVERED' || !order.deliveredAt) {
    return null
  }
  if (!options.useMockClock && item.warrantyExpiresOn != null && typeof item.warrantyActive === 'boolean') {
    return {
      startsOnLabel: formatCalendarDateVN(item.warrantyStartsOn ?? order.deliveredAt),
      expiresOnLabel: formatCalendarDateVN(item.warrantyExpiresOn),
      active: item.warrantyActive,
    }
  }
  const currentNow = options.now ?? (options.useMockClock ? getVnNow() : new Date())
  const computed = computeWarrantyStatus(order.deliveredAt, item.warrantyMonths, currentNow)
  return {
    startsOnLabel: formatCalendarDateVN(order.deliveredAt),
    expiresOnLabel: formatCalendarDateVN(computed.expiresAt),
    active: computed.active,
  }
}

/**
 * Số tiền cần thu hộ khi giao hàng.
 * - Khi có `order.money.collectOnDelivery` từ API (kể cả bằng 0): đọc trực tiếp.
 * - Khi ở chế độ mock không có `money`: chỉ thu `totalDue` với đơn COD ở `CONFIRMED` hoặc `SHIPPING`, các trường hợp còn lại là 0.
 */
export function resolveCollectOnDelivery(order: Order): number {
  if (order.money && typeof order.money.collectOnDelivery === 'number') {
    return order.money.collectOnDelivery
  }
  if (order.paymentMethod === 'COD' && (order.status === 'CONFIRMED' || order.status === 'SHIPPING')) {
    return order.totalDue
  }
  return 0
}
