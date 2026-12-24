import { Package, QrCode, Star } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../../shared/auth/AuthContext'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Badge, Button, Card, EmptyState, MoneyText, OrderStatusPill, PaymentStatusPill, SkuTag } from '../../../shared/ui'
import { formatDateTimeVN } from '../../../shared/utils/format'
import type { OrderStatus } from '../types'

const FILTER_TABS: Array<{ value: 'ALL' | OrderStatus; label: string }> = [
  { value: 'ALL', label: 'Tất cả' },
  { value: 'PENDING', label: 'Chờ xác nhận' },
  { value: 'CONFIRMED', label: 'Đã xác nhận' },
  { value: 'SHIPPING', label: 'Đang giao' },
  { value: 'DELIVERED', label: 'Đã giao' },
  { value: 'CANCELLED', label: 'Đã hủy' },
]

export function OrdersPage() {
  useStoreVersion()
  const { user } = useAuth()
  const [statusFilter, setStatusFilter] = useState<'ALL' | OrderStatus>('ALL')

  if (!user) return null

  const allOrders = mockStore.listOrders(user.id).filter(o => (user.role === 'ADMIN' ? o.userId === user.id : true))
  const orders = statusFilter === 'ALL' ? allOrders : allOrders.filter(o => o.status === statusFilter)

  return (
    <div className="container-app space-y-6 py-8">
      <div>
        <h1 className="text-2xl font-extrabold text-slate-900">Đơn hàng của tôi</h1>
        <p className="mt-1 text-sm text-slate-600">
          Theo dõi trạng thái giao nhận, mở lại mã QR còn hạn, tra thời hạn bảo hành và gửi đánh giá sau khi nhận máy.
        </p>
      </div>

      <div className="flex flex-wrap gap-2">
        {FILTER_TABS.map(tab => (
          <Button
            key={tab.value}
            size="sm"
            variant={statusFilter === tab.value ? 'primary' : 'outline'}
            onClick={() => setStatusFilter(tab.value)}
          >
            {tab.label}
          </Button>
        ))}
      </div>

      {orders.length === 0 ? (
        <EmptyState
          icon={<Package size={24} />}
          title="Chưa có đơn hàng nào ở trạng thái này"
          description="Khi bạn đặt mua laptop, đơn hàng sẽ hiển thị đầy đủ tại đây."
          action={
            <Link to="/products">
              <Button>Mua sắm ngay</Button>
            </Link>
          }
        />
      ) : (
        <div className="space-y-4">
          {orders.map(order => (
            <Card key={order.id} className="p-5 space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 pb-3">
                <div className="flex flex-wrap items-center gap-2 text-xs">
                  <code className="font-code text-sm font-black text-slate-900">{order.orderCode}</code>
                  <Badge tone="blue">{order.paymentMethod}</Badge>
                  <OrderStatusPill status={order.status} />
                  <PaymentStatusPill status={order.paymentStatus} />
                </div>
                <span className="text-xs text-slate-500">Đặt lúc {formatDateTimeVN(order.createdAt)}</span>
              </div>

              <div className="space-y-2">
                {order.items.map(item => (
                  <div key={item.id} className="flex flex-wrap items-center justify-between gap-2 text-xs">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-bold text-slate-900">{item.productName}</span>
                      <SkuTag sku={item.sku} />
                      <span className="text-slate-500">× {item.quantity}</span>
                    </div>
                    <MoneyText amount={item.lineTotal} className="text-slate-800" />
                  </div>
                ))}
              </div>

              <div className="flex flex-wrap items-center justify-between gap-3 border-t border-slate-100 pt-3">
                <div className="text-xs text-slate-600">
                  Tổng thanh toán: <MoneyText amount={order.totalDue} className="text-base text-blue-700" />
                  {order.voucherCode && <span className="ml-2 text-emerald-700">(Mã {order.voucherCode})</span>}
                </div>
                <div className="flex flex-wrap gap-2">
                  {order.paymentMethod === 'QR' && order.status === 'PENDING' && (
                    <Link to={`/orders/${order.id}/payment`}>
                      <Button size="sm" variant="primary">
                        <QrCode size={14} /> Mở thanh toán QR
                      </Button>
                    </Link>
                  )}
                  {order.status === 'DELIVERED' && (
                    <Link to={`/orders/${order.id}/review`}>
                      <Button size="sm" variant="outline">
                        <Star size={14} /> Đánh giá
                      </Button>
                    </Link>
                  )}
                  <Link to={`/orders/${order.id}`}>
                    <Button size="sm" variant="outline">
                      Xem chi tiết →
                    </Button>
                  </Link>
                </div>
              </div>
            </Card>
          ))}
        </div>
      )}
    </div>
  )
}
