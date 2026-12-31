import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, QrCode, Star } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import {
  Badge,
  Button,
  Card,
  EmptyState,
  ErrorBanner,
  Modal,
  MoneyText,
  OrderStatusPill,
  PaymentStatusPill,
  SkuTag,
  useToast,
} from '../../../shared/ui'
import { formatDateTimeVN } from '../../../shared/utils/format'
import { cancelOrderAction, fetchOrderById } from '../api'
import { OrderTimeline } from '../components/OrderTimeline'
import { WarrantyCard } from '../components/WarrantyCard'
import { canCustomerCancelOrder, resolveCollectOnDelivery } from '../orderViewModel'

export function OrderDetailPage() {
  const storeVersion = useStoreVersion()
  const { id } = useParams()
  const { user } = useAuth()
  const { toast } = useToast()
  const queryClient = useQueryClient()
  const [cancelOpen, setCancelOpen] = useState(false)
  const [cancelReason, setCancelReason] = useState('')
  const [error, setError] = useState('')
  const [realNowMs, setRealNowMs] = useState(() => Date.now())

  const orderId = Number(id)
  const validOrderId = Number.isInteger(orderId) && orderId > 0
  const useMockClock = isModuleMockEnabled('order')
  const mockVersion = useMockClock ? storeVersion : 0

  const { data: order, isLoading, error: loadError } = useQuery({
    queryKey: ['orders', 'detail', orderId, user?.id, mockVersion],
    queryFn: () => fetchOrderById(orderId, user!.id),
    enabled: Boolean(user) && validOrderId,
  })

  useEffect(() => {
    if (useMockClock || !order || order.status !== 'PENDING' || order.paymentMethod !== 'QR' || !order.payBy) {
      return
    }
    const remainingMs = new Date(order.payBy).getTime() - Date.now()
    if (remainingMs <= 0) {
      setRealNowMs(Date.now())
      return
    }
    const timer = window.setTimeout(() => {
      setRealNowMs(Date.now())
      void queryClient.invalidateQueries({ queryKey: ['orders', 'detail', order.id] })
    }, remainingMs + 50)
    return () => window.clearTimeout(timer)
  }, [useMockClock, order?.id, order?.status, order?.paymentMethod, order?.payBy, queryClient])

  if (!user) return null

  if (!validOrderId) {
    return (
      <div className="container-app py-12">
        <EmptyState
          title="Không thể xem đơn hàng"
          description="Mã đơn hàng không hợp lệ."
          action={
            <Link to="/orders">
              <Button>Về danh sách đơn hàng</Button>
            </Link>
          }
        />
      </div>
    )
  }

  if (isLoading) {
    return (
      <div className="container-app py-12">
        <p role="status" className="text-sm text-slate-500">Đang tải thông tin đơn hàng…</p>
      </div>
    )
  }

  if (loadError || !order) {
    return (
      <div className="container-app py-12">
        <EmptyState
          title="Không thể xem đơn hàng"
          description={loadError ? normalizeApiError(loadError).message : 'Không tìm thấy đơn hàng.'}
          action={
            <Link to="/orders">
              <Button>Về danh sách đơn hàng</Button>
            </Link>
          }
        />
      </div>
    )
  }

  const canCustomerCancel = canCustomerCancelOrder(order, {
    useMockClock,
    now: useMockClock ? undefined : new Date(realNowMs),
  })
  const collectOnDelivery = resolveCollectOnDelivery(order)

  const handleCancel = async () => {
    setError('')
    try {
      await cancelOrderAction(order.id, user.id, cancelReason.trim() || 'Khách hàng tự hủy trước xác nhận')
      await queryClient.invalidateQueries({ queryKey: ['orders'] })
      setCancelOpen(false)
      toast(`Đã hủy đơn ${order.orderCode}.`, 'info')
    } catch (err) {
      setError(normalizeApiError(err).message)
    }
  }

  return (
    <div className="container-app space-y-6 py-8">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <Link to="/orders" className="inline-flex items-center gap-1 text-xs font-semibold text-blue-600 hover:underline">
            <ArrowLeft size={14} /> Danh sách đơn hàng
          </Link>
          <div className="mt-2 flex flex-wrap items-center gap-2">
            <h1 className="font-code text-2xl font-extrabold text-slate-900">{order.orderCode}</h1>
            <Badge tone="blue">{order.paymentMethod}</Badge>
            <OrderStatusPill status={order.status} />
            <PaymentStatusPill status={order.paymentStatus} />
          </div>
          <p className="mt-1 text-xs text-slate-500">Đặt lúc {formatDateTimeVN(order.createdAt)}</p>
        </div>

        <div className="flex flex-wrap gap-2">
          {order.paymentMethod === 'QR' && (
            <Link to={`/orders/${order.id}/payment`}>
              <Button variant={order.status === 'PENDING' ? 'primary' : 'outline'}>
                <QrCode size={15} /> Thông tin thanh toán QR
              </Button>
            </Link>
          )}
          {order.status === 'DELIVERED' && (
            <Link to={`/orders/${order.id}/review`}>
              <Button variant="primary">
                <Star size={15} /> Đánh giá đơn hàng
              </Button>
            </Link>
          )}
          {canCustomerCancel && (
            <Button variant="danger" onClick={() => { setCancelReason(''); setError(''); setCancelOpen(true) }}>
              Hủy đơn
            </Button>
          )}
        </div>
      </div>

      {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

      {order.cancelReason && (
        <div className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-xs text-rose-900">
          <strong>Lý do hủy đơn:</strong> {order.cancelReason}
        </div>
      )}
      {order.failureReason && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-xs text-amber-950">
          <strong>Lý do giao thất bại:</strong> {order.failureReason}
        </div>
      )}

      <div className="grid gap-6 lg:grid-cols-12">
        <div className="space-y-6 lg:col-span-8">
          <Card className="p-5 space-y-3">
            <h2 className="text-base font-bold text-slate-900">Sản phẩm đã chốt lúc đặt (bản sao cố định)</h2>
            <div className="divide-y divide-slate-100">
              {order.items.map(item => (
                <div key={item.id} className="flex flex-wrap items-start justify-between gap-3 py-3 text-xs">
                  <div className="space-y-1">
                    <div className="flex items-center gap-2">
                      <span className="font-bold text-slate-900">{item.productName}</span>
                      <SkuTag sku={item.sku} />
                    </div>
                    <p className="text-slate-600">{item.configuration}</p>
                    <p className="text-slate-500">
                      Đơn giá chốt: <MoneyText amount={item.unitPrice} className="text-slate-800" /> × {item.quantity} ·
                      Bảo hành {item.warrantyMonths} tháng
                    </p>
                  </div>
                  <MoneyText amount={item.lineTotal} className="text-sm text-blue-700" />
                </div>
              ))}
            </div>

            <div className="space-y-1.5 border-t border-slate-200 pt-3 text-xs">
              <div className="flex justify-between text-slate-600">
                <span>Tạm tính</span>
                <MoneyText amount={order.subtotal} className="text-slate-900" />
              </div>
              <div className="flex justify-between text-slate-600">
                <span>Giảm giá {order.voucherCode ? `(${order.voucherCode})` : ''}</span>
                <span className="tabular-nums font-bold text-emerald-700">
                  {order.discountAmount > 0 ? `−${order.discountAmount.toLocaleString('vi-VN')} đ` : '0 đ'}
                </span>
              </div>
              <div className="flex justify-between text-slate-600">
                <span>Phí vận chuyển</span>
                <span>{order.shippingFee === 0 ? 'Miễn phí' : `${order.shippingFee.toLocaleString('vi-VN')} đ`}</span>
              </div>
              <div className="flex justify-between border-t border-slate-200 pt-2 text-sm">
                <span className="font-bold text-slate-900">Tổng giá trị đơn</span>
                <MoneyText amount={order.totalDue} className="text-lg text-blue-700" />
              </div>
              <div className="flex justify-between text-xs text-slate-600">
                <span>Thu hộ khi giao</span>
                <MoneyText amount={collectOnDelivery} className="text-slate-900" />
              </div>
              {order.money && order.money.received > 0 && (
                <div className="flex justify-between text-xs text-slate-600">
                  <span>Đã thanh toán</span>
                  <MoneyText amount={order.money.received} className="text-emerald-700" />
                </div>
              )}
              {order.money && order.money.refundPending > 0 && (
                <div className="flex justify-between text-xs font-semibold text-amber-800">
                  <span>Khoản chờ hoàn tiền</span>
                  <MoneyText amount={order.money.refundPending} className="text-amber-800" />
                </div>
              )}
              {order.money && order.money.refunded > 0 && (
                <div className="flex justify-between text-xs text-emerald-700">
                  <span>Đã hoàn tiền</span>
                  <MoneyText amount={order.money.refunded} className="text-emerald-700" />
                </div>
              )}
            </div>
          </Card>

          <WarrantyCard order={order} />

          <Card className="p-5 space-y-4">
            <h2 className="text-base font-bold text-slate-900">Lịch sử trạng thái đơn</h2>
            <OrderTimeline history={order.history} />
          </Card>
        </div>

        <div className="space-y-4 lg:col-span-4">
          <Card className="p-5 space-y-2.5 text-xs">
            <h2 className="text-sm font-bold text-slate-900">Thông tin giao nhận</h2>
            <p><span className="text-slate-500">Người nhận:</span> <strong>{order.recipientName}</strong></p>
            <p><span className="text-slate-500">Điện thoại:</span> <strong className="font-code">{order.recipientPhone}</strong></p>
            <p><span className="text-slate-500">Địa chỉ:</span> {order.shippingAddress}</p>
            {order.shippingTrackingCode && (
              <p>
                <span className="text-slate-500">Mã vận đơn:</span>{' '}
                <code className="font-code font-bold text-blue-700">{order.shippingTrackingCode}</code>
              </p>
            )}
          </Card>
        </div>
      </div>

      <Modal open={cancelOpen} onClose={() => { setCancelOpen(false); setError('') }} title={`Hủy đơn hàng ${order.orderCode}`}>
        <div className="space-y-4 text-sm">
          {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}
          <p className="text-xs text-slate-600">
            {order.paymentMethod === 'COD'
              ? 'Đơn COD đang chờ xác nhận chưa giữ máy nên hủy đơn không làm thay đổi kho.'
              : 'Hủy đơn QR trước khi báo chuyển khoản sẽ giải phóng ngay phần máy đang giữ tạm.'}
          </p>
          <textarea
            rows={3}
            value={cancelReason}
            onChange={e => setCancelReason(e.target.value)}
            placeholder="Nhập lý do hủy (tùy chọn)..."
            className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
          />
          <div className="flex justify-end gap-2">
            <Button variant="outline" onClick={() => setCancelOpen(false)}>
              Giữ lại đơn
            </Button>
            <Button variant="danger" onClick={() => void handleCancel()}>
              Xác nhận hủy đơn
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  )
}
