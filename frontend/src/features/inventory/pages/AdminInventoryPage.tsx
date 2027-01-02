import { keepPreviousData, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { useAuth } from '../../../shared/auth/AuthContext'
import { canOpen } from '../../../shared/auth/moduleAccess'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { fetchAdminOrders } from '../../order/api'
import {
  Badge,
  Button,
  DataTable,
  ErrorBanner,
  Modal,
  MoneyText,
  OrderStatusPill,
  SkuTag,
  useToast,
} from '../../../shared/ui'
import { formatDateTimeVN } from '../../../shared/utils/format'
import { fetchAdminInventory, fetchAdminMovements, fetchAdminSuppliers } from '../api'
import { StockAdjustModal } from '../components/StockAdjustModal'
import { StockImportModal } from '../components/StockImportModal'
import { formatApiError, inventoryQueryKeys, inventoryQueryScope } from '../viewModel'

export function AdminInventoryPage() {
  const storeVersion = useStoreVersion()
  const isMock = isModuleMockEnabled('inventory')
  const scope = inventoryQueryScope(isMock, storeVersion)
  const queryClient = useQueryClient()
  const { user: admin } = useAuth()
  const { toast } = useToast()

  const [tab, setTab] = useState<'inventory' | 'movements'>('inventory')
  const [importOpen, setImportOpen] = useState(false)
  const [adjustVariantId, setAdjustVariantId] = useState<number | null>(null)
  const [holdingModalVariantId, setHoldingModalVariantId] = useState<number | null>(null)

  const inventoryQuery = useQuery({
    queryKey: inventoryQueryKeys.inventory(scope),
    queryFn: fetchAdminInventory,
    placeholderData: keepPreviousData,
  })
  const movementsQuery = useQuery({
    queryKey: inventoryQueryKeys.movements(scope),
    queryFn: () => fetchAdminMovements(),
    placeholderData: keepPreviousData,
  })
  const suppliersQuery = useQuery({
    queryKey: inventoryQueryKeys.suppliers(scope),
    queryFn: fetchAdminSuppliers,
    placeholderData: keepPreviousData,
  })

  if (!admin) return null

  const rows = inventoryQuery.data ?? []
  const movements = movementsQuery.data ?? []
  const suppliers = suppliersQuery.data ?? []

  const refreshAfterMutation = () => {
    void queryClient.invalidateQueries({ queryKey: inventoryQueryKeys.allInventoryRoot })
    void queryClient.invalidateQueries({ queryKey: inventoryQueryKeys.allMovementsRoot })
    void queryClient.invalidateQueries({ queryKey: inventoryQueryKeys.catalogRoot })
    void queryClient.invalidateQueries({ queryKey: inventoryQueryKeys.adminProductsRoot })
    void queryClient.invalidateQueries({ queryKey: inventoryQueryKeys.adminProductRoot })
  }

  const canReadHoldingOrders = !isMock && canOpen('orders')
  const holdingOrdersQuery = useQuery({
    queryKey: ['admin', 'inventory', 'holding-orders'],
    queryFn: () => fetchAdminOrders(),
    enabled: canReadHoldingOrders && holdingModalVariantId !== null,
    retry: false,
  })

  const holdingOrders =
    holdingModalVariantId === null
      ? []
      : isMock
        ? mockStore.getHoldingOrdersForVariant(holdingModalVariantId)
        : (holdingOrdersQuery.data ?? []).filter(
            o =>
              ((o.status === 'PENDING' && o.paymentMethod === 'QR') || o.status === 'CONFIRMED') &&
              o.items.some(i => i.variantId === holdingModalVariantId),
          )
  const holdingSku = holdingModalVariantId !== null ? (rows.find(r => r.variantId === holdingModalVariantId)?.sku ?? '') : ''

  const activeError =
    tab === 'inventory'
      ? (inventoryQuery.error ?? suppliersQuery.error)
      : movementsQuery.error

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-extrabold text-slate-900">
            Tồn kho theo SKU (<code className="font-code text-base">sku_inventory</code>)
          </h1>
          <p className="mt-1 text-xs text-slate-500">
            Công thức: <strong>Có thể bán = Trong kho đạt chuẩn − Giữ tạm QR − Giữ cho đơn đã xác nhận</strong>. Bấm vào
            số đang giữ để xem thông tin liên quan.
          </p>
        </div>
        <Button onClick={() => setImportOpen(true)}>
          <Plus size={16} /> Nhập kho theo lô
        </Button>
      </div>

      {activeError && (
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex-1">
            <ErrorBanner message={formatApiError(activeError)} />
          </div>
          <Button
            size="sm"
            variant="outline"
            onClick={() => {
              void inventoryQuery.refetch()
              void movementsQuery.refetch()
              void suppliersQuery.refetch()
            }}
          >
            Thử lại
          </Button>
        </div>
      )}

      <div className="flex gap-2">
        <Button size="sm" variant={tab === 'inventory' ? 'primary' : 'outline'} onClick={() => setTab('inventory')}>
          Tồn khả dụng theo SKU ({rows.length})
        </Button>
        <Button size="sm" variant={tab === 'movements' ? 'primary' : 'outline'} onClick={() => setTab('movements')}>
          Nhật ký biến động kho ({movements.length})
        </Button>
      </div>

      {tab === 'inventory' ? (
        inventoryQuery.isPending && rows.length === 0 ? (
          <p className="py-8 text-center text-xs text-slate-500">Đang tải tồn kho...</p>
        ) : (
          <DataTable
            rows={rows}
            rowKey={r => r.variantId}
            columns={[
              {
                key: 'sku',
                header: 'SKU',
                render: r => <SkuTag sku={r.sku} />,
              },
              {
                key: 'product',
                header: 'Mẫu & Cấu hình',
                render: r => (
                  <div>
                    <p className="font-bold text-slate-900">{r.productName}</p>
                    <p className="text-xs text-slate-500">{r.configuration}</p>
                  </div>
                ),
              },
              {
                key: 'onHand',
                header: 'Trong kho',
                align: 'right',
                render: r => <span className="font-code font-bold text-slate-900">{r.onHand}</span>,
              },
              {
                key: 'temp',
                header: 'Giữ tạm QR',
                align: 'right',
                render: r =>
                  r.temporaryQty > 0 ? (
                    <button
                      type="button"
                      onClick={() => setHoldingModalVariantId(r.variantId)}
                      className="font-code rounded-md bg-amber-100 px-2 py-0.5 font-bold text-amber-800 hover:bg-amber-200 cursor-pointer"
                    >
                      {r.temporaryQty}
                    </button>
                  ) : (
                    <span className="font-code text-slate-400">0</span>
                  ),
              },
              {
                key: 'conf',
                header: 'Giữ đã duyệt',
                align: 'right',
                render: r =>
                  r.confirmedQty > 0 ? (
                    <button
                      type="button"
                      onClick={() => setHoldingModalVariantId(r.variantId)}
                      className="font-code rounded-md bg-blue-100 px-2 py-0.5 font-bold text-blue-800 hover:bg-blue-200 cursor-pointer"
                    >
                      {r.confirmedQty}
                    </button>
                  ) : (
                    <span className="font-code text-slate-400">0</span>
                  ),
              },
              {
                key: 'avail',
                header: 'Có thể bán',
                align: 'right',
                render: r => (
                  <Badge tone={r.availableQty === 0 ? 'rose' : r.availableQty === 1 ? 'amber' : 'emerald'}>
                    <span className="font-code">{r.availableQty}</span>
                  </Badge>
                ),
              },
              {
                key: 'action',
                header: 'Kiểm kê',
                align: 'right',
                render: r => (
                  <Button size="sm" variant="outline" onClick={() => setAdjustVariantId(r.variantId)}>
                    Điều chỉnh
                  </Button>
                ),
              },
            ]}
          />
        )
      ) : movementsQuery.isPending && movements.length === 0 ? (
        <p className="py-8 text-center text-xs text-slate-500">Đang tải nhật ký biến động...</p>
      ) : (
        <DataTable
          rows={movements}
          rowKey={m => m.id}
          columns={[
            {
              key: 'time',
              header: 'Thời gian',
              render: m => <span className="text-xs text-slate-500">{formatDateTimeVN(m.createdAt)}</span>,
            },
            {
              key: 'kind',
              header: 'Loại',
              render: m => (
                <Badge
                  tone={
                    m.kind === 'IMPORT'
                      ? 'emerald'
                      : m.kind === 'EXPORT'
                        ? 'blue'
                        : m.kind === 'RETURN'
                          ? 'amber'
                          : 'slate'
                  }
                >
                  {m.kind}
                </Badge>
              ),
            },
            { key: 'sku', header: 'SKU', render: m => <SkuTag sku={m.sku} /> },
            {
              key: 'delta',
              header: 'Biến động',
              align: 'right',
              render: m => (
                <div className="font-code text-xs font-bold">
                  <span className={m.delta > 0 ? 'text-emerald-700' : m.delta < 0 ? 'text-rose-600' : 'text-slate-600'}>
                    {m.delta > 0 ? `+${m.delta}` : m.delta}
                  </span>
                  {m.damagedQty > 0 && <span className="ml-1.5 text-rose-600">(Lỗi: {m.damagedQty})</span>}
                </div>
              ),
            },
            {
              key: 'ref',
              header: 'Mã lô / Giá vốn',
              render: m => (
                <div className="text-xs">
                  {m.referenceCode && (
                    <div>
                      <code className="font-code font-bold">{m.referenceCode}</code>
                      {m.supplierCode && <span className="ml-1 text-slate-400">({m.supplierCode})</span>}
                    </div>
                  )}
                  {m.unitCost !== null && (
                    <div className="text-slate-500">
                      Vốn: <MoneyText amount={m.unitCost} />
                    </div>
                  )}
                  {!m.referenceCode && m.orderId !== null && (
                    <span className="font-code text-blue-700">Đơn DH{m.orderId}</span>
                  )}
                </div>
              ),
            },
            {
              key: 'reason',
              header: 'Lý do & Người thực hiện',
              render: m => (
                <div className="text-xs">
                  <p className="text-slate-800">{m.reason ?? '—'}</p>
                  <p className="text-slate-400">{m.actorName ?? (m.actorId !== null ? `Admin #${m.actorId}` : '—')}</p>
                </div>
              ),
            },
          ]}
        />
      )}

      {importOpen && (
        <StockImportModal
          open={importOpen}
          adminId={admin.id}
          suppliers={suppliers}
          inventoryRows={rows}
          onClose={() => setImportOpen(false)}
          onSuccess={msg => toast(msg, 'success')}
          onSettled={refreshAfterMutation}
        />
      )}

      {adjustVariantId !== null && (
        <StockAdjustModal
          key={adjustVariantId}
          variantId={adjustVariantId}
          inventoryRows={rows}
          adminId={admin.id}
          onClose={() => setAdjustVariantId(null)}
          onSuccess={msg => toast(msg, 'success')}
          onSettled={refreshAfterMutation}
        />
      )}

      <Modal
        open={holdingModalVariantId !== null}
        onClose={() => setHoldingModalVariantId(null)}
        title={`Các đơn hàng đang giữ SKU ${holdingSku}`}
      >
        <div className="space-y-2.5 text-xs">
          {!isMock && !canReadHoldingOrders ? (
            <p className="text-slate-600 leading-relaxed">
              Module đơn hàng chưa được bật trong cấu hình hiện tại. Vui lòng bật <code className="font-code">order</code>{' '}
              để tra cứu trực tiếp danh sách đơn đang giữ hàng.
            </p>
          ) : !isMock && holdingOrdersQuery.isPending ? (
            <p role="status" className="text-slate-500 py-2">Đang tải danh sách đơn đang giữ SKU {holdingSku}...</p>
          ) : !isMock && holdingOrdersQuery.error ? (
            <div className="space-y-2">
              <ErrorBanner message={formatApiError(holdingOrdersQuery.error)} />
              <Button size="sm" variant="outline" onClick={() => void holdingOrdersQuery.refetch()}>
                Thử lại
              </Button>
            </div>
          ) : holdingOrders.length === 0 ? (
            <p className="text-slate-500">Hiện không còn đơn nào giữ SKU này.</p>
          ) : (
            <>
              {holdingOrders.map(o => (
                <div key={o.id} className="flex items-center justify-between rounded-xl border border-slate-200 p-3">
                  <div>
                    <strong className="font-code text-slate-900">{o.orderCode}</strong>
                    <span className="ml-2 text-slate-500">{o.recipientName}</span>
                    <div className="mt-1 flex flex-wrap gap-1.5">
                      <Badge tone="blue">{o.paymentMethod}</Badge>
                      <OrderStatusPill status={o.status} />
                      <Badge tone={o.status === 'PENDING' ? 'amber' : 'emerald'}>
                        {o.status === 'PENDING' ? 'Giữ tạm QR' : 'Giữ chắc'}
                      </Badge>
                    </div>
                  </div>
                  <span className="font-code font-bold text-amber-700">
                    Giữ {o.items.filter(i => i.variantId === holdingModalVariantId).reduce((s, i) => s + i.quantity, 0)} máy
                  </span>
                </div>
              ))}
              {canOpen('orders') && (
                <div className="pt-1 text-right">
                  <Link
                    to="/admin/orders"
                    onClick={() => setHoldingModalVariantId(null)}
                    className="font-semibold text-blue-600 hover:underline"
                  >
                    Mở trang xử lý đơn hàng →
                  </Link>
                </div>
              )}
            </>
          )}
        </div>
      </Modal>
    </div>
  )
}
