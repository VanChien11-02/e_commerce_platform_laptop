import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import {
  Button,
  Card,
  EmptyState,
  ErrorBanner,
  MoneyText,
  OrderStatusPill,
  PaymentStatusPill,
  SkuTag,
  useToast,
} from '../../../shared/ui'
import { cancelOrderAction } from '../../order/api'
import { fetchOrderPaymentDetail, reportQrTransferAction } from '../api'
import { QrPaymentPanel } from '../components/QrPaymentPanel'
import { computeEffectiveNow, getNextPaymentMilestoneDelayMs } from '../paymentViewModel'

export function DemoOrderPaymentPage() {
  const storeVersion = useStoreVersion()
  const { id } = useParams()
  const { user } = useAuth()
  const { toast } = useToast()
  const queryClient = useQueryClient()
  const [error, setError] = useState('')
  const [tickNowMs, setTickNowMs] = useState(() => Date.now())

  const orderId = Number(id)
  const validOrderId = Number.isInteger(orderId) && orderId > 0
  const useMock = isModuleMockEnabled('payment')
  const mockVersion = useMock ? storeVersion : 0

  const {
    data: detail,
    dataUpdatedAt,
    isLoading,
    error: loadError,
  } = useQuery({
    queryKey: ['payment', 'order', orderId, user?.id, mockVersion],
    queryFn: () => fetchOrderPaymentDetail(orderId, user!.id),
    enabled: Boolean(user) && validOrderId,
  })

  const fetchedAtMs = dataUpdatedAt || Date.now()
  const effectiveNow = detail
    ? computeEffectiveNow(detail.serverNow, fetchedAtMs, tickNowMs, useMock)
    : new Date(tickNowMs)

  // Live 1-second countdown in real mode while the QR order is still PENDING
  useEffect(() => {
    if (useMock || !detail || detail.paymentMethod !== 'QR' || detail.status !== 'PENDING') {
      return
    }
    setTickNowMs(Date.now())
    const interval = window.setInterval(() => {
      setTickNowMs(Date.now())
    }, 1000)
    return () => window.clearInterval(interval)
  }, [useMock, detail?.orderId, detail?.status, detail?.paymentMethod, dataUpdatedAt])

  // Auto-refetch right when payBy or holdUntil elapses according to server clock
  useEffect(() => {
    if (useMock || !detail) return
    const delayMs = getNextPaymentMilestoneDelayMs(detail, computeEffectiveNow(detail.serverNow, fetchedAtMs, Date.now(), false).getTime())
    if (delayMs === null) return
    const timer = window.setTimeout(() => {
      setTickNowMs(Date.now())
      void queryClient.invalidateQueries({ queryKey: ['payment', 'order', detail.orderId] })
      void queryClient.invalidateQueries({ queryKey: ['orders'] })
    }, delayMs + 100)
    return () => window.clearTimeout(timer)
  }, [useMock, detail?.orderId, detail?.status, detail?.payBy, detail?.holdUntil, detail?.serverNow, fetchedAtMs, queryClient])

  const reportMutation = useMutation({
    mutationFn: () => reportQrTransferAction(orderId, user!.id),
    onSuccess: async result => {
      setError('')
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['payment'] }),
        queryClient.invalidateQueries({ queryKey: ['orders'] }),
      ])
      toast(
        result.alreadyReported
          ? 'Bạn đã báo chuyển khoản trước đó. Cửa hàng đang đối chiếu trong thời hạn giữ máy.'
          : 'Đã gửi thông báo chuyển khoản. Cửa hàng sẽ đối chiếu trong thời hạn giữ máy.',
        'info',
      )
    },
    onError: err => {
      setError(normalizeApiError(err).message)
    },
  })

  const cancelMutation = useMutation({
    mutationFn: () => cancelOrderAction(orderId, user!.id, 'Khách hủy vì chưa chuyển khoản'),
    onSuccess: async () => {
      setError('')
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['payment'] }),
        queryClient.invalidateQueries({ queryKey: ['orders'] }),
      ])
      toast(`Đã hủy đơn ${detail?.orderCode ?? `#${orderId}`} và nhả lượng máy đang giữ tạm.`, 'info')
    },
    onError: err => {
      setError(normalizeApiError(err).message)
    },
  })

  if (!user) return null

  if (!validOrderId) {
    return (
      <div className="container-app py-12">
        <EmptyState
          title="Không thể mở trang thanh toán"
          description="Mã đơn hàng không hợp lệ."
          action={
            <Link to="/orders">
              <Button>Về đơn hàng của tôi</Button>
            </Link>
          }
        />
      </div>
    )
  }

  if (isLoading) {
    return (
      <div className="container-app py-12">
        <p role="status" className="text-sm text-slate-500">
          Đang tải thông tin thanh toán QR…
        </p>
      </div>
    )
  }

  if (loadError || !detail) {
    return (
      <div className="container-app py-12">
        <EmptyState
          title="Không thể mở trang thanh toán"
          description={loadError ? normalizeApiError(loadError).message : 'Không tìm thấy đơn hàng.'}
          action={
            <Link to="/orders">
              <Button>Về đơn hàng của tôi</Button>
            </Link>
          }
        />
      </div>
    )
  }

  return (
    <div className="container-app space-y-6 py-8">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <Link
            to={`/orders/${detail.orderId}`}
            className="inline-flex items-center gap-1 text-xs font-semibold text-blue-600 hover:underline"
          >
            <ArrowLeft size={14} /> Chi tiết đơn {detail.orderCode}
          </Link>
          <div className="mt-2 flex flex-wrap items-center gap-2">
            <h1 className="text-2xl font-extrabold text-slate-900">Thanh toán QR · {detail.orderCode}</h1>
            <OrderStatusPill status={detail.status} />
            <PaymentStatusPill status={detail.paymentStatus} />
          </div>
        </div>
      </div>

      {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

      {detail.paymentMethod !== 'QR' ? (
        <Card className="p-6 text-sm text-slate-600">
          Đơn hàng <code className="font-code font-bold">{detail.orderCode}</code> dùng phương thức thanh toán{' '}
          <strong>COD</strong>, không có mã chuyển khoản QR.
        </Card>
      ) : (
        <div className="grid gap-6 lg:grid-cols-12">
          <div className="lg:col-span-8">
            <QrPaymentPanel
              detail={detail}
              effectiveNow={effectiveNow}
              reporting={reportMutation.isPending}
              cancelling={cancelMutation.isPending}
              onReportTransferred={() => {
                if (!reportMutation.isPending) reportMutation.mutate()
              }}
              onCancelUnpaid={() => {
                if (!cancelMutation.isPending) cancelMutation.mutate()
              }}
            />
          </div>
          <div className="lg:col-span-4">
            <Card className="p-5 space-y-3 text-xs">
              <h3 className="text-sm font-bold text-slate-900">Tóm tắt đơn {detail.orderCode}</h3>
              <div className="space-y-2">
                {detail.items.map(i => (
                  <div key={i.id} className="flex justify-between gap-2">
                    <span>
                      {i.productName} <SkuTag sku={i.sku} /> × {i.quantity}
                    </span>
                    <MoneyText amount={i.lineTotal} />
                  </div>
                ))}
              </div>
              <div className="border-t border-slate-200 pt-2 space-y-1.5">
                <div className="flex justify-between text-sm">
                  <span className="font-bold">Cần chuyển</span>
                  <MoneyText amount={detail.totalDue} className="text-blue-700" />
                </div>
                <div className="flex justify-between text-slate-600">
                  <span>Đã đối chiếu</span>
                  <MoneyText amount={detail.money.received} className="text-emerald-700" />
                </div>
                {detail.money.refundPending > 0 && (
                  <div className="flex justify-between text-amber-800">
                    <span>Đang chờ hoàn</span>
                    <MoneyText amount={detail.money.refundPending} />
                  </div>
                )}
                {detail.money.refunded > 0 && (
                  <div className="flex justify-between text-slate-600">
                    <span>Đã hoàn</span>
                    <MoneyText amount={detail.money.refunded} />
                  </div>
                )}
              </div>
            </Card>
          </div>
        </div>
      )}
    </div>
  )
}
