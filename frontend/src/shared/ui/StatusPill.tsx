import type { OrderStatus, PaymentStatus, RefundStatus } from '../mock/types'
import { Badge, type BadgeTone } from './Badge'

const ORDER_STATUS_MAP: Record<OrderStatus, { label: string; tone: BadgeTone }> = {
  PENDING: { label: 'Chờ xác nhận', tone: 'amber' },
  CONFIRMED: { label: 'Đã xác nhận', tone: 'blue' },
  SHIPPING: { label: 'Đang giao', tone: 'blue' },
  DELIVERED: { label: 'Đã giao', tone: 'emerald' },
  RETURNING: { label: 'Chờ hàng về', tone: 'amber' },
  RETURNED: { label: 'Đã nhận lại', tone: 'slate' },
  CANCELLED: { label: 'Đã hủy', tone: 'rose' },
}

const PAYMENT_STATUS_MAP: Record<PaymentStatus, { label: string; tone: BadgeTone }> = {
  UNPAID: { label: 'Chưa thanh toán', tone: 'slate' },
  PENDING_VERIFICATION: { label: 'Chờ đối chiếu', tone: 'amber' },
  PAID: { label: 'Đã thanh toán', tone: 'emerald' },
  EXPIRED: { label: 'Hết hạn giữ', tone: 'rose' },
  REVIEW_REQUIRED: { label: 'Cần xử lý', tone: 'rose' },
}

const REFUND_STATUS_MAP: Record<RefundStatus, { label: string; tone: BadgeTone }> = {
  NONE: { label: 'Không hoàn', tone: 'slate' },
  PENDING: { label: 'Chờ hoàn tiền', tone: 'amber' },
  REFUNDED: { label: 'Đã hoàn tiền', tone: 'emerald' },
}

export function OrderStatusPill({ status }: { status: OrderStatus }) {
  const cfg = ORDER_STATUS_MAP[status]
  return <Badge tone={cfg.tone}>{cfg.label}</Badge>
}

export function PaymentStatusPill({ status }: { status: PaymentStatus }) {
  const cfg = PAYMENT_STATUS_MAP[status]
  return <Badge tone={cfg.tone}>{cfg.label}</Badge>
}

export function RefundStatusPill({ status }: { status: RefundStatus }) {
  const cfg = REFUND_STATUS_MAP[status]
  return <Badge tone={cfg.tone}>{cfg.label}</Badge>
}
