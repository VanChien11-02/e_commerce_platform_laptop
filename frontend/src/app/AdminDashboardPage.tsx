import { ArrowRight, Clock, PackageCheck, QrCode, Warehouse } from 'lucide-react'
import { Link } from 'react-router-dom'
import { mockStore } from '../shared/mock/mockStore'
import { useStoreVersion } from '../shared/mock/useMockStore'
import { Badge, Card, MoneyText, OrderStatusPill, SkuTag } from '../shared/ui'

export function AdminDashboardPage() {
  useStoreVersion()
  const state = mockStore.getState()
  const inventories = mockStore.getAllSkuInventory()

  const pendingQrOrders = state.orders.filter(o => o.paymentMethod === 'QR' && o.status === 'PENDING')
  const pendingCodOrders = state.orders.filter(o => o.paymentMethod === 'COD' && o.status === 'PENDING')
  const lowStockSkus = inventories.filter(i => i.availableQty <= 1)

  // Separate COD collected on delivery vs verified QR minus refunded (never double count QR on delivery)
  const codCollected = state.orders
    .filter(o => o.paymentMethod === 'COD' && o.status === 'DELIVERED')
    .reduce((sum, o) => sum + o.totalDue, 0)
  const qrNetCollected = state.bankTransactions
    .filter(tx => tx.status === 'VERIFIED')
    .reduce((sum, tx) => sum + tx.amount - (tx.refundStatus === 'REFUNDED' ? tx.refundAmount : 0), 0)
  const netCollected = codCollected + qrNetCollected

  const urgentOrders = state.orders.filter(o => o.status === 'PENDING' || o.status === 'RETURNING')

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-extrabold text-slate-900">Tổng quan vận hành cửa hàng</h1>
        <p className="mt-1 text-xs text-slate-500">
          Theo dõi ưu tiên đơn QR sắp hết hạn giữ, đơn COD chờ xác nhận, tồn khả dụng SKU và doanh thu thực thu không cộng trùng.
        </p>
      </div>

      {/* 4 KPI Cards */}
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <Card className="p-4 space-y-1">
          <div className="flex items-center justify-between text-xs text-slate-500">
            <span>Đơn QR chờ đối chiếu</span>
            <QrCode size={16} className="text-amber-600" />
          </div>
          <div className="font-code text-2xl font-extrabold text-amber-600">{pendingQrOrders.length}</div>
          <p className="text-[11px] text-slate-400">Ưu tiên hạn giữ 30 phút gần nhất</p>
        </Card>

        <Card className="p-4 space-y-1">
          <div className="flex items-center justify-between text-xs text-slate-500">
            <span>Đơn COD chờ xác nhận</span>
            <PackageCheck size={16} className="text-blue-600" />
          </div>
          <div className="font-code text-2xl font-extrabold text-blue-700">{pendingCodOrders.length}</div>
          <p className="text-[11px] text-slate-400">Chưa giữ máy cho đến khi xác nhận</p>
        </Card>

        <Card className="p-4 space-y-1">
          <div className="flex items-center justify-between text-xs text-slate-500">
            <span>SKU sắp hết / hết bán (≤ 1)</span>
            <Warehouse size={16} className="text-rose-600" />
          </div>
          <div className="font-code text-2xl font-extrabold text-rose-600">{lowStockSkus.length}</div>
          <p className="text-[11px] text-slate-400">Kiểm tra phần đang giữ trước khi nhập</p>
        </Card>

        <Card className="p-4 space-y-1">
          <div className="flex items-center justify-between text-xs text-slate-500">
            <span>Thực thu ròng (COD + QR)</span>
            <Clock size={16} className="text-emerald-600" />
          </div>
          <MoneyText amount={netCollected} className="text-xl text-emerald-700" />
          <p className="text-[11px] text-slate-400">
            COD đã giao: {codCollected.toLocaleString('vi-VN')} đ · QR: {qrNetCollected.toLocaleString('vi-VN')} đ
          </p>
        </Card>
      </div>

      <div className="grid gap-6 lg:grid-cols-12">
        <Card className="lg:col-span-7 p-5 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="text-base font-bold text-slate-900">Đơn hàng cần xử lý ngay</h2>
            <Link to="/admin/orders" className="inline-flex items-center gap-1 text-xs font-semibold text-blue-600 hover:underline">
              Mở xử lý đơn <ArrowRight size={14} />
            </Link>
          </div>
          {urgentOrders.length === 0 ? (
            <p className="text-xs text-slate-500 py-4 text-center">Không có đơn chờ xử lý.</p>
          ) : (
            <div className="divide-y divide-slate-100 text-xs">
              {urgentOrders.map(o => (
                <div key={o.id} className="flex flex-wrap items-center justify-between gap-2 py-3">
                  <div>
                    <div className="flex items-center gap-2">
                      <code className="font-code font-black text-slate-900">{o.orderCode}</code>
                      <Badge tone="blue">{o.paymentMethod}</Badge>
                      <OrderStatusPill status={o.status} />
                    </div>
                    <p className="mt-0.5 text-slate-500">
                      {o.recipientName} · {o.items.map(i => `${i.quantity}×${i.sku}`).join(', ')}
                    </p>
                  </div>
                  <MoneyText amount={o.totalDue} className="text-blue-700" />
                </div>
              ))}
            </div>
          )}
        </Card>

        <Card className="lg:col-span-5 p-5 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="text-base font-bold text-slate-900">Cảnh báo tồn kho theo SKU</h2>
            <Link to="/admin/inventory" className="inline-flex items-center gap-1 text-xs font-semibold text-blue-600 hover:underline">
              Mở trang kho <ArrowRight size={14} />
            </Link>
          </div>
          <div className="space-y-2 text-xs">
            {lowStockSkus.map(inv => (
              <div key={inv.variantId} className="flex items-center justify-between rounded-xl border border-slate-200 bg-slate-50 p-3">
                <div className="flex items-center gap-2">
                  <SkuTag sku={inv.sku} />
                  <span className="text-slate-600">
                    Kho: <strong className="font-code">{inv.onHand}</strong> · Giữ:{' '}
                    <strong className="font-code">{inv.temporaryQty + inv.confirmedQty}</strong>
                  </span>
                </div>
                <Badge tone={inv.availableQty === 0 ? 'rose' : 'amber'}>Bán: {inv.availableQty}</Badge>
              </div>
            ))}
          </div>
        </Card>
      </div>
    </div>
  )
}
