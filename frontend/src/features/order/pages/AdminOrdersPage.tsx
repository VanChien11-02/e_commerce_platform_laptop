import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Search } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { canOpen } from '../../../shared/auth/moduleAccess'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import {
  Badge,
  Button,
  Card,
  DataTable,
  ErrorBanner,
  ListSkeleton,
  Modal,
  MoneyText,
  OrderStatusPill,
  PaymentStatusPill,
  SkuTag,
  useToast,
} from '../../../shared/ui'
import { formatDateTimeVN } from '../../../shared/utils/format'
import {
  cancelAdminOrderAction,
  completeReturnOrderAction,
  confirmCodOrderAction,
  deliverOrderAction,
  fetchAdminOrderById,
  fetchAdminOrders,
  markReturningOrderAction,
  shipOrderAction,
  completePickupOrderAction,
} from '../api'
import { OrderActionButtons } from '../components/OrderActionButtons'
import { OrderMoneyBreakdown } from '../components/OrderMoneyBreakdown'
import { OrderTimeline } from '../components/OrderTimeline'
import { OrderDeliverySummary } from '../components/OrderDeliverySummary'
import { resolveCollectOnDelivery } from '../orderViewModel'
import type { Order, OrderStatus } from '../types'

const ADMIN_ORDER_STATUS_TABS: Array<{ value: 'ALL' | OrderStatus; label: string }> = [
  { value: 'ALL', label: 'Tất cả' },
  { value: 'PENDING', label: 'Chờ xác nhận' },
  { value: 'CONFIRMED', label: 'Đã xác nhận' },
  { value: 'SHIPPING', label: 'Đang giao' },
  { value: 'RETURNING', label: 'Chờ hàng về' },
  { value: 'RETURNED', label: 'Đã nhận lại' },
  { value: 'DELIVERED', label: 'Đã giao' },
  { value: 'CANCELLED', label: 'Đã hủy' },
]

export function AdminOrdersPage() {
  const storeVersion = useStoreVersion()
  const { user: admin } = useAuth()
  const { toast } = useToast()
  const queryClient = useQueryClient()
  const [search, setSearch] = useState('')
  const [statusFilter, setStatusFilter] = useState<'ALL' | OrderStatus>('ALL')
  const [selectedOrderId, setSelectedOrderId] = useState<number | null>(null)
  const [error, setError] = useState('')
  const [pickupOrder,setPickupOrder]=useState<Order|null>(null)
  const [pickupPending,setPickupPending]=useState(false)
  const [pickupError,setPickupError]=useState('')

  // Modals for cancel / returning / return inspection
  const [reasonModal, setReasonModal] = useState<{ mode: 'cancel' | 'returning'; order: Order } | null>(null)
  const [reasonText, setReasonText] = useState('')
  const [modalError, setModalError] = useState('')
  const [returnModalOrder, setReturnModalOrder] = useState<Order | null>(null)
  const [returnCounts, setReturnCounts] = useState<Record<number, { good: number; damaged: number; note: string }>>({})

  const mockVersion = isModuleMockEnabled('order') ? storeVersion : 0
  const trimmedSearch = search.trim()

  const { data: orders = [], isLoading, error: loadError } = useQuery({
    queryKey: ['orders', 'admin', statusFilter, trimmedSearch, mockVersion],
    queryFn: () =>
      fetchAdminOrders({
        status: statusFilter === 'ALL' ? undefined : statusFilter,
        keyword: trimmedSearch || undefined,
      }),
    enabled: Boolean(admin),
  })

  const { data: selectedOrderDetail } = useQuery({
    queryKey: ['orders', 'admin', 'detail', selectedOrderId, mockVersion],
    queryFn: () => fetchAdminOrderById(selectedOrderId!),
    enabled: Boolean(admin) && selectedOrderId !== null,
  })

  if (!admin) return null

  const selectedOrder =
    selectedOrderId !== null
      ? (selectedOrderDetail ?? orders.find(o => o.id === selectedOrderId) ?? null)
      : null

  const refreshOrders = () => queryClient.invalidateQueries({ queryKey: ['orders'] })

  const runAction = async (fn: () => Promise<Order>, successMsg: string) => {
    setError('')
    try {
      await fn()
      await refreshOrders()
      toast(successMsg, 'success')
    } catch (err) {
      setError(normalizeApiError(err).message)
    }
  }

  const openReturnInspection = (order: Order) => {
    const initial: Record<number, { good: number; damaged: number; note: string }> = {}
    for (const item of order.items) {
      initial[item.variantId] = { good: item.quantity, damaged: 0, note: '' }
    }
    setModalError('')
    setReturnCounts(initial)
    setReturnModalOrder(order)
  }

  const submitReturnInspection = async () => {
    if (!returnModalOrder) return
    setModalError('')
    const payload = returnModalOrder.items.map(i => ({
      variantId: i.variantId,
      goodQty: Number(returnCounts[i.variantId]?.good ?? 0),
      damagedQty: Number(returnCounts[i.variantId]?.damaged ?? 0),
      note: returnCounts[i.variantId]?.note ?? '',
    }))
    try {
      await completeReturnOrderAction(returnModalOrder.id, admin.id, payload)
      await refreshOrders()
      toast(`Đã ghi nhận nhận lại hàng cho đơn ${returnModalOrder.orderCode}.`, 'success')
      setReturnModalOrder(null)
    } catch (err) {
      setModalError(normalizeApiError(err).message)
    }
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h1 className="text-xl font-extrabold text-slate-900">Xử lý đơn hàng</h1>
          <p className="mt-1 text-xs text-slate-500">
            Mặc định ưu tiên đơn chờ xác nhận lâu nhất và đơn chờ hàng quay về. Mỗi đơn chỉ hiện thao tác hợp lệ tiếp theo.
          </p>
        </div>
        {canOpen('payment') && (
          <Link to="/admin/payments">
            <Button size="sm" variant="outline">
              Mở hàng đợi đối soát QR →
            </Button>
          </Link>
        )}
      </div>

      {loadError && <ErrorBanner message={normalizeApiError(loadError).message} />}
      {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="relative flex-1 min-w-[240px] max-w-md">
          <Search size={15} className="pointer-events-none absolute top-3 left-3 text-slate-400" />
          <input
            value={search}
            onChange={e => setSearch(e.target.value)}
            placeholder="Tìm mã đơn (DH1041), SĐT, SKU..."
            className="w-full rounded-xl border border-slate-300 bg-white py-2 pr-3 pl-9 text-sm focus:border-blue-500 focus:outline-none"
          />
        </div>
        <div className="flex flex-wrap gap-1.5">
          {ADMIN_ORDER_STATUS_TABS.map(tab => (
            <Button key={tab.value} size="sm" variant={statusFilter === tab.value ? 'primary' : 'outline'} onClick={() => setStatusFilter(tab.value)}>
              {tab.label}
            </Button>
          ))}
        </div>
      </div>

      {isLoading ? (
        <ListSkeleton rows={4} label="Đang tải danh sách đơn hàng…" />
      ) : (
        <DataTable
          rows={orders}
          rowKey={o => o.id}
          columns={[
            {
              key: 'code',
              header: 'Mã đơn / Khách',
              render: o => (
                <div>
                  <button
                    type="button"
                    onClick={() => setSelectedOrderId(o.id)}
                    className="font-code font-black text-blue-700 hover:underline cursor-pointer"
                  >
                    {o.orderCode}
                  </button>
                  <p className="text-xs text-slate-600">
                    {o.recipientName} · <span className="font-code">{o.recipientPhone}</span>
                  </p>
                  <p className="text-[11px] text-slate-500">{formatDateTimeVN(o.createdAt)}</p>
                </div>
              ),
            },
            {
              key: 'items',
              header: 'SKU & Số lượng',
              render: o => (
                <div className="space-y-1">
                  {o.items.map(i => (
                    <div key={i.id} className="flex items-center gap-1.5 text-xs">
                      <SkuTag sku={i.sku} />
                      <span className="font-code font-bold">× {i.quantity}</span>
                    </div>
                  ))}
                </div>
              ),
            },
            {
              key: 'total',
              header: 'Cần thu / PTTT',
              align: 'right',
              render: o => (
                <div className="text-xs">
                  <MoneyText amount={o.totalDue} className="text-slate-900" />
                  <div className="mt-0.5 flex justify-end gap-1">
                    <Badge tone="blue">{o.paymentMethod}</Badge>
                  </div>
                </div>
              ),
            },
            {
              key: 'status',
              header: 'Trạng thái',
              render: o => (
                <div className="flex flex-col items-start gap-1">
                  <OrderStatusPill status={o.status} />
                  <PaymentStatusPill status={o.paymentStatus} />
                </div>
              ),
            },
            {
              key: 'actions',
              header: 'Thao tác hợp lệ',
              align: 'right',
              render: o => (
                <div className="flex justify-end">
                  <OrderActionButtons
                    order={o}
                    onConfirmCod={() =>
                      void runAction(
                        () => confirmCodOrderAction(o.id, admin.id),
                        `Đã xác nhận đơn COD ${o.orderCode} và giữ máy theo SKU.`,
                      )
                    }
                    onCancel={() => {
                      setModalError('')
                      setReasonText('')
                      setReasonModal({ mode: 'cancel', order: o })
                    }}
                    onShip={() =>
                      void runAction(
                        () => shipOrderAction(o.id, admin.id),
                        `Đã xuất kho bàn giao vận chuyển cho đơn ${o.orderCode}.`,
                      )
                    }
                    onDeliver={() =>
                      void runAction(
                        () => deliverOrderAction(o.id, admin.id),
                        `Đã giao thành công đơn ${o.orderCode} và kích hoạt bảo hành.`,
                      )
                    }
                    onReturning={() => {
                      setModalError('')
                      setReasonText('')
                      setReasonModal({ mode: 'returning', order: o })
                    }}
                    onCompleteReturn={() => openReturnInspection(o)}
                    onPickup={()=>{setPickupError('');setPickupOrder(o)}}
                  />
                </div>
              ),
            },
          ]}
        />
      )}

      <Modal open={Boolean(pickupOrder)} onClose={()=>{if(!pickupPending)setPickupOrder(null)}} title="Bàn giao máy tại cửa hàng">
        {pickupOrder&&<div className="space-y-4 text-sm"><p>{pickupOrder.paymentMethod==='QR'?'Đơn đã thanh toán QR. Xác nhận khách đã nhận đủ máy; không thu thêm tiền.':'Xác nhận khách đã nhận đủ máy theo SKU và cửa hàng đã thu tiền COD:'}</p>
          <MoneyText amount={pickupOrder.paymentMethod==='QR'?0:pickupOrder.totalDue} className="text-xl text-blue-700"/>
          <p className="text-xs text-slate-600">Thao tác xuất kho, ghi nhận đã nhận máy và bắt đầu bảo hành trong cùng giao dịch. Không tạo mã vận đơn.</p>
          {pickupError&&<ErrorBanner message={pickupError}/>}
          <Button disabled={pickupPending} onClick={()=>void(async()=>{setPickupPending(true);setPickupError('');try{await completePickupOrderAction(pickupOrder.id);await refreshOrders();toast(pickupOrder.paymentMethod==='QR'?'Đã bàn giao tại cửa hàng, không thu thêm tiền.':'Đã bàn giao và thu COD tại cửa hàng.','success');setPickupOrder(null)}catch(failure){setPickupError(normalizeApiError(failure).message)}finally{setPickupPending(false)}})()}>{pickupPending?'Đang hoàn tất…':pickupOrder.paymentMethod==='QR'?'Đã giao máy, không thu thêm':'Đã giao máy và thu đủ COD'}</Button>
        </div>}
      </Modal>
      {/* Detail modal */}
      <Modal
        open={Boolean(selectedOrder)}
        onClose={() => setSelectedOrderId(null)}
        title={selectedOrder ? `Chi tiết đơn ${selectedOrder.orderCode}` : ''}
        maxWidth="max-w-2xl"
      >
        {selectedOrder && (
          <div className="space-y-4 text-xs">
            <div className="flex flex-wrap items-center gap-2">
              <Badge tone="blue">{selectedOrder.paymentMethod}</Badge>
              <OrderStatusPill status={selectedOrder.status} />
              <PaymentStatusPill status={selectedOrder.paymentStatus} />
              {selectedOrder.transferCode && <SkuTag sku={`CK: ${selectedOrder.transferCode}`} />}
            </div>
            <Card className="p-3.5 space-y-1">
              <p><strong>Người nhận:</strong> {selectedOrder.recipientName} ({selectedOrder.recipientPhone})</p>
              <p><strong>Địa chỉ:</strong> {selectedOrder.shippingAddress}</p>
              <p><strong>Thu hộ khi giao:</strong>{' '}
                <MoneyText
                  amount={resolveCollectOnDelivery(selectedOrder)}
                  className="text-blue-700"
                />
              </p>
              <OrderMoneyBreakdown money={selectedOrder.money} variant="inline" />
            </Card>
            <OrderDeliverySummary delivery={selectedOrder.delivery}/>
            <div>
              <h4 className="mb-2 font-bold text-slate-900">Phiếu soạn hàng theo SKU</h4>
              <div className="space-y-2">
                {selectedOrder.items.map(i => (
                  <div key={i.id} className="rounded-xl border border-slate-200 p-3 flex justify-between gap-2">
                    <div>
                      <div className="flex items-center gap-1.5">
                        <span className="font-bold">{i.productName}</span>
                        <SkuTag sku={i.sku} />
                      </div>
                      <p className="text-slate-500 mt-0.5">{i.configuration}</p>
                    </div>
                    <div className="text-right font-code font-bold">SL: {i.quantity}</div>
                  </div>
                ))}
              </div>
            </div>
            <div>
              <h4 className="mb-2 font-bold text-slate-900">Lịch sử trạng thái</h4>
              <OrderTimeline history={selectedOrder.history} deliveryMethod={selectedOrder.delivery?.method} />
            </div>
          </div>
        )}
      </Modal>

      {/* Cancel / Returning reason modal */}
      <Modal
        open={Boolean(reasonModal)}
        onClose={() => { setReasonModal(null); setModalError('') }}
        title={
          reasonModal?.mode === 'cancel'
            ? `Hủy đơn ${reasonModal.order.orderCode}`
            : `Ghi nhận giao thất bại — ${reasonModal?.order.orderCode}`
        }
      >
        <div className="space-y-3 text-sm">
          {modalError && <ErrorBanner message={modalError} onDismiss={() => setModalError('')} />}
          <textarea
            rows={3}
            value={reasonText}
            onChange={e => setReasonText(e.target.value)}
            placeholder={
              reasonModal?.mode === 'cancel'
                ? 'Nhập lý do hủy (vd: Hết hàng A32, khách yêu cầu hủy trước giao)...'
                : 'Nhập lý do giao thất bại (vd: Khách từ chối nhận, không liên lạc được)...'
            }
            className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
          />
          <div className="flex justify-end gap-2">
            <Button variant="outline" onClick={() => { setReasonModal(null); setModalError('') }}>
              Đóng
            </Button>
            <Button
              variant={reasonModal?.mode === 'cancel' ? 'danger' : 'primary'}
              onClick={async () => {
                if (!reasonModal) return
                setModalError('')
                const { mode, order } = reasonModal
                try {
                  if (mode === 'cancel') {
                    await cancelAdminOrderAction(order.id, admin.id, reasonText.trim() || 'Quản trị viên hủy đơn')
                    await refreshOrders()
                    toast(`Đã hủy đơn ${order.orderCode}.`, 'success')
                  } else {
                    await markReturningOrderAction(order.id, admin.id, reasonText.trim() || 'Khách từ chối nhận')
                    await refreshOrders()
                    toast(`Đã chuyển đơn ${order.orderCode} sang Chờ hàng về.`, 'success')
                  }
                  setReasonModal(null)
                } catch (err) {
                  setModalError(normalizeApiError(err).message)
                }
              }}
            >
              Xác nhận
            </Button>
          </div>
        </div>
      </Modal>

      {/* Return inspection modal */}
      <Modal
        open={Boolean(returnModalOrder)}
        onClose={() => { setReturnModalOrder(null); setModalError('') }}
        title={returnModalOrder ? `Kiểm tra hàng hoàn — ${returnModalOrder.orderCode}` : ''}
      >
        {returnModalOrder && (
          <div className="space-y-4 text-xs">
            {modalError && <ErrorBanner message={modalError} onDismiss={() => setModalError('')} />}
            <p className="text-slate-600">
              Chỉ cộng vào tồn bán được những chiếc <strong>đạt kiểm tra</strong>. Máy bị móp/lỗi ghi vào cột{' '}
              <strong>Máy lỗi (cách ly)</strong> và không cộng lại tồn bán.
            </p>
            {returnModalOrder.items.map(item => {
              const entry = returnCounts[item.variantId] ?? { good: item.quantity, damaged: 0, note: '' }
              return (
                <div key={item.id} className="rounded-xl border border-slate-200 p-3 space-y-2">
                  <div className="flex items-center justify-between">
                    <span className="font-bold text-slate-900">
                      {item.productName} <SkuTag sku={item.sku} />
                    </span>
                    <span className="font-code">Tổng cần nhận: {item.quantity}</span>
                  </div>
                  <div className="grid grid-cols-2 gap-2">
                    <div>
                      <label className="mb-1 block font-semibold text-emerald-700">Đạt kiểm tra (nhập kho)</label>
                      <input
                        type="number"
                        min={0}
                        max={item.quantity}
                        value={entry.good}
                        onChange={e =>
                          setReturnCounts(prev => ({
                            ...prev,
                            [item.variantId]: { ...entry, good: Number(e.target.value) },
                          }))
                        }
                        className="w-full rounded-lg border border-slate-300 px-2.5 py-1.5 font-code"
                      />
                    </div>
                    <div>
                      <label className="mb-1 block font-semibold text-rose-700">Máy lỗi (cách ly)</label>
                      <input
                        type="number"
                        min={0}
                        max={item.quantity}
                        value={entry.damaged}
                        onChange={e =>
                          setReturnCounts(prev => ({
                            ...prev,
                            [item.variantId]: { ...entry, damaged: Number(e.target.value) },
                          }))
                        }
                        className="w-full rounded-lg border border-slate-300 px-2.5 py-1.5 font-code"
                      />
                    </div>
                  </div>
                  <input
                    value={entry.note}
                    onChange={e =>
                      setReturnCounts(prev => ({
                        ...prev,
                        [item.variantId]: { ...entry, note: e.target.value },
                      }))
                    }
                    placeholder="Ghi chú biên bản kiểm tra (nếu có máy lỗi)..."
                    className="w-full rounded-lg border border-slate-300 px-2.5 py-1.5"
                  />
                </div>
              )
            })}
            <div className="flex justify-end gap-2">
              <Button variant="outline" onClick={() => setReturnModalOrder(null)}>
                Hủy
              </Button>
              <Button onClick={() => void submitReturnInspection()}>Chốt nhận lại hàng</Button>
            </div>
          </div>
        )}
      </Modal>
    </div>
  )
}
