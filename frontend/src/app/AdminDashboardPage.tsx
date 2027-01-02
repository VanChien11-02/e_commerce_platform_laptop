import { useQuery } from '@tanstack/react-query'
import {
  ArrowRight,
  BarChart3,
  Clock,
  Download,
  PackageCheck,
  QrCode,
  TicketPercent,
  TrendingUp,
  Warehouse,
} from 'lucide-react'
import { useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { fetchAdminInventory, fetchAdminMovements } from '../features/inventory/api'
import { fetchAdminOrders } from '../features/order/api'
import { fetchAdminBankTransactions } from '../features/payment/api'
import { listAdminVouchers } from '../features/voucher/api'
import { isModuleMockEnabled } from '../shared/api/featureFlags'
import { normalizeApiError } from '../shared/api/httpClient'
import { canOpen } from '../shared/auth/moduleAccess'
import { useStoreVersion } from '../shared/mock/useMockStore'
import { Badge, Button, Card, ErrorBanner, MoneyText, OrderStatusPill, SkuTag } from '../shared/ui'
import {
  buildBusinessAnalyticsCsv,
  computeDashboardAnalytics,
  triggerCsvDownload,
  type AnalyticsPeriod,
} from './dashboardAnalytics'
import { RevenueOrdersChart } from './RevenueOrdersChart'

const PERIOD_OPTIONS: Array<{ value: AnalyticsPeriod; label: string }> = [
  { value: '7d', label: '7 ngày' },
  { value: '30d', label: '30 ngày' },
  { value: 'all', label: 'Tất cả' },
]

export function AdminDashboardPage() {
  const storeVersion = useStoreVersion()
  const [period, setPeriod] = useState<AnalyticsPeriod>('all')
  const orderMock = isModuleMockEnabled('order')
  const inventoryMock = isModuleMockEnabled('inventory')
  const paymentMock = isModuleMockEnabled('payment')
  const voucherMock = isModuleMockEnabled('voucher')
  const voucherAvailable = voucherMock || canOpen('voucher')

  const ordersQuery = useQuery({
    queryKey: ['admin', 'dashboard', 'orders', orderMock ? storeVersion : 'real'],
    queryFn: () => fetchAdminOrders(),
  })

  const inventoryQuery = useQuery({
    queryKey: ['admin', 'dashboard', 'inventory', inventoryMock ? storeVersion : 'real'],
    queryFn: () => fetchAdminInventory(),
  })

  const transactionsQuery = useQuery({
    queryKey: ['admin', 'dashboard', 'transactions', paymentMock ? storeVersion : 'real'],
    queryFn: () => fetchAdminBankTransactions(),
  })

  const importMovementsQuery = useQuery({
    queryKey: ['admin', 'dashboard', 'import-movements', inventoryMock ? storeVersion : 'real'],
    queryFn: () => fetchAdminMovements({ kind: 'IMPORT' }),
  })

  const vouchersQuery = useQuery({
    queryKey: ['admin', 'dashboard', 'vouchers', voucherMock ? storeVersion : 'real'],
    queryFn: () => listAdminVouchers(),
    enabled: voucherAvailable,
  })

  const isLoading = ordersQuery.isPending || inventoryQuery.isPending || transactionsQuery.isPending
  const firstError = ordersQuery.error ?? inventoryQuery.error ?? transactionsQuery.error

  const orders = ordersQuery.data ?? []
  const inventories = inventoryQuery.data ?? []
  const transactions = transactionsQuery.data ?? []
  const importMovements = importMovementsQuery.data ?? []
  const vouchers = vouchersQuery.data ?? []

  const analytics = useMemo(
    () => computeDashboardAnalytics(orders, importMovements, vouchers, period),
    [orders, importMovements, vouchers, period],
  )

  const pendingQrOrders = orders.filter(o => o.paymentMethod === 'QR' && o.status === 'PENDING')
  const pendingCodOrders = orders.filter(o => o.paymentMethod === 'COD' && o.status === 'PENDING')
  const lowStockSkus = inventories.filter(i => i.availableQty <= 1)

  // Tách COD thu khi giao thành công và QR đã đối chiếu trừ phần đã hoàn (không cộng trùng khi giao đơn QR).
  const codCollected = orders
    .filter(o => o.paymentMethod === 'COD' && o.status === 'DELIVERED')
    .reduce((sum, o) => sum + o.totalDue, 0)
  const qrNetCollected = transactions
    .filter(tx => tx.status === 'VERIFIED')
    .reduce((sum, tx) => sum + tx.amount - (tx.refundStatus === 'REFUNDED' ? tx.refundAmount : 0), 0)
  const netCollected = codCollected + qrNetCollected

  const urgentOrders = orders.filter(o => o.status === 'PENDING' || o.status === 'RETURNING')

  const handleExportCsv = () => {
    const csv = buildBusinessAnalyticsCsv(analytics)
    const dateStamp = new Date().toISOString().slice(0, 10)
    triggerCsvDownload(csv, `bao-cao-kinh-doanh-${period}-${dateStamp}.csv`)
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-extrabold text-slate-900">Tổng quan vận hành cửa hàng</h1>
        <p className="mt-1 text-xs text-slate-500">
          Theo dõi ưu tiên đơn QR sắp hết hạn giữ, đơn COD chờ xác nhận, tồn khả dụng SKU, doanh thu thực thu và hiệu quả kinh doanh.
        </p>
      </div>

      {firstError && (
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex-1">
            <ErrorBanner message={normalizeApiError(firstError).message} />
          </div>
          <Button
            size="sm"
            variant="outline"
            onClick={() => {
              void ordersQuery.refetch()
              void inventoryQuery.refetch()
              void transactionsQuery.refetch()
              void importMovementsQuery.refetch()
              if (voucherAvailable) void vouchersQuery.refetch()
            }}
          >
            Thử lại
          </Button>
        </div>
      )}

      {isLoading && !firstError ? (
        <p role="status" className="py-12 text-center text-sm text-slate-500">
          Đang tải số liệu vận hành...
        </p>
      ) : (
        <>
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

          {/* Business Analytics & Chapter 5 Profitability Section */}
          <Card className="p-5 space-y-5">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div>
                <div className="flex items-center gap-2">
                  <BarChart3 size={18} className="text-blue-600" />
                  <h2 className="text-base font-bold text-slate-900">Biểu đồ &amp; phân tích hiệu quả kinh doanh</h2>
                </div>
                <p className="mt-0.5 text-xs text-slate-500">
                  Theo dõi doanh thu và đơn hàng theo ngày, tỷ lệ sử dụng mã LAP300 và ước tính biên lợi nhuận gộp từ giá vốn lô nhập.
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <div className="inline-flex rounded-xl border border-slate-200 bg-slate-50 p-1 text-xs">
                  {PERIOD_OPTIONS.map(opt => (
                    <button
                      key={opt.value}
                      type="button"
                      onClick={() => setPeriod(opt.value)}
                      className={`rounded-lg px-2.5 py-1 font-semibold transition cursor-pointer ${
                        period === opt.value
                          ? 'bg-blue-600 text-white shadow-xs'
                          : 'text-slate-600 hover:text-slate-900'
                      }`}
                    >
                      {opt.label}
                    </button>
                  ))}
                </div>
                <Button size="sm" variant="outline" onClick={handleExportCsv}>
                  <Download size={14} /> Xuất CSV
                </Button>
              </div>
            </div>

            <RevenueOrdersChart series={analytics.dailySeries} />

            <div className="grid gap-4 lg:grid-cols-2">
              {/* Gross Profit Margin Card */}
              <div className="rounded-2xl border border-slate-200 bg-slate-50/80 p-4 space-y-3 text-xs">
                <div className="flex items-center justify-between">
                  <span className="inline-flex items-center gap-1.5 font-bold text-slate-900">
                    <TrendingUp size={15} className="text-emerald-600" /> Ước tính biên lợi nhuận gộp (đơn đã giao)
                  </span>
                  <Badge tone={analytics.margin.grossProfit >= 0 ? 'emerald' : 'rose'}>
                    {analytics.margin.grossMarginPct !== null
                      ? `Biên lãi: ${analytics.margin.grossMarginPct}%`
                      : 'Chưa có đơn giao'}
                  </Badge>
                </div>

                <div className="grid grid-cols-2 gap-2.5">
                  <div className="rounded-xl bg-white p-3 border border-slate-200/80">
                    <span className="text-[11px] text-slate-500 block">Doanh thu hàng ({analytics.margin.deliveredOrderCount} đơn)</span>
                    <MoneyText amount={analytics.margin.goodsRevenue} className="text-sm text-slate-900" />
                  </div>
                  <div className="rounded-xl bg-white p-3 border border-slate-200/80">
                    <span className="text-[11px] text-slate-500 block">Giảm giá voucher</span>
                    <span className="font-code text-sm font-bold text-amber-700">
                      −{analytics.margin.voucherDiscount.toLocaleString('vi-VN')} đ
                    </span>
                  </div>
                  <div className="rounded-xl bg-white p-3 border border-slate-200/80">
                    <span className="text-[11px] text-slate-500 block">Giá vốn lô nhập ({analytics.margin.coveredUnits}/{analytics.margin.totalUnits} máy)</span>
                    <span className="font-code text-sm font-bold text-slate-700">
                      −{analytics.margin.estimatedCogs.toLocaleString('vi-VN')} đ
                    </span>
                  </div>
                  <div className="rounded-xl bg-emerald-50/80 p-3 border border-emerald-200">
                    <span className="text-[11px] text-emerald-800 block font-semibold">Lợi nhuận gộp ước tính</span>
                    <MoneyText
                      amount={analytics.margin.grossProfit}
                      className={`text-sm ${analytics.margin.grossProfit >= 0 ? 'text-emerald-700' : 'text-rose-700'}`}
                    />
                  </div>
                </div>

                <p className="text-[11px] text-slate-500">
                  Công thức: <strong>Doanh thu hàng − Giá vốn bình quân lô IMPORT − Giảm giá voucher</strong> (chưa trừ phí giao cửa hàng chịu và chi phí quảng cáo).
                </p>

                {!importMovementsQuery.isPending && analytics.margin.missingCostSkus.length > 0 && (
                  <p className="rounded-lg border border-amber-200 bg-amber-50 px-2.5 py-1.5 text-[11px] text-amber-900">
                    Lưu ý: Chưa có phiếu nhập giá vốn cho SKU: <strong>{analytics.margin.missingCostSkus.join(', ')}</strong>.
                  </p>
                )}
              </div>

              {/* LAP300 Voucher Effectiveness Card */}
              <div className="rounded-2xl border border-slate-200 bg-slate-50/80 p-4 space-y-3 text-xs">
                <div className="flex items-center justify-between">
                  <span className="inline-flex items-center gap-1.5 font-bold text-slate-900">
                    <TicketPercent size={15} className="text-blue-600" /> Hiệu quả voucher chiến dịch LAP300
                  </span>
                  <Badge tone="blue">
                    {analytics.lap300.usageLimit != null
                      ? `${analytics.lap300.usageCount}/${analytics.lap300.usageLimit} lượt (${analytics.lap300.usageRatePct ?? 0}%)`
                      : `${analytics.lap300.usageCount} lượt dùng`}
                  </Badge>
                </div>

                {analytics.lap300.usageLimit != null && (
                  <div className="space-y-1">
                    <div className="h-2 w-full overflow-hidden rounded-full bg-slate-200">
                      <div
                        className="h-full rounded-full bg-blue-600 transition-all"
                        style={{ width: `${Math.min(100, analytics.lap300.usageRatePct ?? 0)}%` }}
                      />
                    </div>
                    <div className="flex justify-between text-[11px] text-slate-500">
                      <span>Tỷ lệ tiêu thụ hạn mức mã LAP300</span>
                      <span className="font-code font-semibold text-blue-700">{analytics.lap300.usageRatePct ?? 0}%</span>
                    </div>
                  </div>
                )}

                <div className="grid grid-cols-2 gap-2.5">
                  <div className="rounded-xl bg-white p-3 border border-slate-200/80">
                    <span className="text-[11px] text-slate-500 block">Đơn giao áp mã LAP300</span>
                    <strong className="font-code text-sm text-blue-700">
                      {analytics.lap300.deliveredOrdersWithCode} đơn ({analytics.lap300.orderAdoptionPct}%)
                    </strong>
                    <span className="mt-0.5 block text-[11px] text-slate-500">
                      Tổng giảm: {analytics.lap300.totalDiscountGiven.toLocaleString('vi-VN')} đ
                    </span>
                  </div>
                  <div className="rounded-xl bg-white p-3 border border-slate-200/80">
                    <span className="text-[11px] text-slate-500 block">Đơn giao không dùng LAP300</span>
                    <strong className="font-code text-sm text-slate-800">
                      {analytics.lap300.deliveredOrdersWithoutCode} đơn
                    </strong>
                    <span className="mt-0.5 block text-[11px] text-slate-500">
                      Lãi gộp TB: {analytics.lap300.avgGrossProfitWithoutCode.toLocaleString('vi-VN')} đ/đơn
                    </span>
                  </div>
                </div>

                <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-blue-100 bg-blue-50/70 px-3 py-2 text-[11px] text-blue-950">
                  <span>
                    Lãi gộp TB đơn có <strong>LAP300</strong>:{' '}
                    <strong className="font-code">{analytics.lap300.avgGrossProfitWithCode.toLocaleString('vi-VN')} đ/đơn</strong>
                  </span>
                  <Link to="/admin/vouchers" className="font-semibold text-blue-700 hover:underline">
                    Quản lý voucher →
                  </Link>
                </div>
              </div>
            </div>
          </Card>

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
              {lowStockSkus.length === 0 ? (
                <p className="text-xs text-slate-500 py-4 text-center">Mọi SKU đang còn đủ tồn bán.</p>
              ) : (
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
              )}
            </Card>
          </div>
        </>
      )}
    </div>
  )
}
