import { ArrowLeft } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Button, Card, EmptyState, ErrorBanner, MoneyText, OrderStatusPill, PaymentStatusPill, SkuTag, useToast } from '../../../shared/ui'
import { cancelOrderAction } from '../../order/api'
import { reportQrTransferAction } from '../api'
import { QrPaymentPanel } from '../components/QrPaymentPanel'

export function DemoOrderPaymentPage() {
  useStoreVersion()
  const { id } = useParams()
  const { user } = useAuth()
  const { toast } = useToast()
  const [error, setError] = useState('')

  if (!user) return null
  const orderId = Number(id)

  let order
  try {
    order = mockStore.getOrderById(orderId, user.id)
  } catch (err) {
    return (
      <div className="container-app py-12">
        <EmptyState
          title="Không thể mở trang thanh toán"
          description={normalizeApiError(err).message}
          action={
            <Link to="/orders">
              <Button>Về đơn hàng của tôi</Button>
            </Link>
          }
        />
      </div>
    )
  }

  const handleReport = async () => {
    setError('')
    try {
      await reportQrTransferAction(order.id, user.id)
      toast('Đã gửi thông báo chuyển khoản. Cửa hàng sẽ đối chiếu trong thời hạn giữ máy.', 'info')
    } catch (err) {
      setError(normalizeApiError(err).message)
    }
  }

  const handleCancelUnpaid = async () => {
    setError('')
    try {
      await cancelOrderAction(order.id, user.id, 'Khách hủy vì chưa chuyển khoản')
      toast(`Đã hủy đơn ${order.orderCode} và nhả lượng máy đang giữ tạm.`, 'info')
    } catch (err) {
      setError(normalizeApiError(err).message)
    }
  }

  return (
    <div className="container-app space-y-6 py-8">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <Link to={`/orders/${order.id}`} className="inline-flex items-center gap-1 text-xs font-semibold text-blue-600 hover:underline">
            <ArrowLeft size={14} /> Chi tiết đơn {order.orderCode}
          </Link>
          <div className="mt-2 flex flex-wrap items-center gap-2">
            <h1 className="text-2xl font-extrabold text-slate-900">Thanh toán QR · {order.orderCode}</h1>
            <OrderStatusPill status={order.status} />
            <PaymentStatusPill status={order.paymentStatus} />
          </div>
        </div>
      </div>

      {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

      {order.paymentMethod !== 'QR' ? (
        <Card className="p-6 text-sm text-slate-600">
          Đơn hàng <code className="font-code font-bold">{order.orderCode}</code> dùng phương thức thanh toán{' '}
          <strong>COD</strong>, không có mã chuyển khoản QR.
        </Card>
      ) : (
        <div className="grid gap-6 lg:grid-cols-12">
          <div className="lg:col-span-8">
            <QrPaymentPanel
              order={order}
              onReportTransferred={() => void handleReport()}
              onCancelUnpaid={() => void handleCancelUnpaid()}
            />
          </div>
          <div className="lg:col-span-4">
            <Card className="p-5 space-y-3 text-xs">
              <h3 className="text-sm font-bold text-slate-900">Tóm tắt đơn {order.orderCode}</h3>
              <div className="space-y-2">
                {order.items.map(i => (
                  <div key={i.id} className="flex justify-between gap-2">
                    <span>
                      {i.productName} <SkuTag sku={i.sku} /> × {i.quantity}
                    </span>
                    <MoneyText amount={i.lineTotal} />
                  </div>
                ))}
              </div>
              <div className="border-t border-slate-200 pt-2 flex justify-between text-sm">
                <span className="font-bold">Cần chuyển</span>
                <MoneyText amount={order.totalDue} className="text-blue-700" />
              </div>
            </Card>
          </div>
        </div>
      )}
    </div>
  )
}
