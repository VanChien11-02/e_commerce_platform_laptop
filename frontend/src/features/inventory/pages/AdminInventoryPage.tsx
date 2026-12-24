import { Plus } from 'lucide-react'
import { useState } from 'react'
import { useAuth } from '../../../shared/auth/AuthContext'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Badge, Button, DataTable, Modal, MoneyText, OrderStatusPill, SkuTag, useToast } from '../../../shared/ui'
import { formatDateTimeVN } from '../../../shared/utils/format'
import { StockAdjustModal } from '../components/StockAdjustModal'
import { StockImportModal } from '../components/StockImportModal'
import type { SkuInventory } from '../types'

export function AdminInventoryPage() {
  useStoreVersion()
  const { user: admin } = useAuth()
  const { toast } = useToast()
  const [tab, setTab] = useState<'inventory' | 'movements'>('inventory')
  const [importOpen, setImportOpen] = useState(false)
  const [adjustInv, setAdjustInv] = useState<SkuInventory | null>(null)
  const [holdingModalVariantId, setHoldingModalVariantId] = useState<number | null>(null)

  if (!admin) return null

  const state = mockStore.getState()
  const rows = mockStore.getAllSkuInventory().map(inv => {
    const variant = state.variants.find(v => v.id === inv.variantId)!
    const product = state.products.find(p => p.id === variant.productId)!
    return { ...inv, variant, product }
  })

  const holdingOrders = holdingModalVariantId ? mockStore.getHoldingOrdersForVariant(holdingModalVariantId) : []
  const holdingSku = holdingModalVariantId ? state.variants.find(v => v.id === holdingModalVariantId)?.sku : ''

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-extrabold text-slate-900">Tồn kho theo SKU (<code className="font-code text-base">sku_inventory</code>)</h1>
          <p className="mt-1 text-xs text-slate-500">
            Công thức: <strong>Có thể bán = Trong kho đạt chuẩn − Giữ tạm QR − Giữ cho đơn đã xác nhận</strong>. Bấm vào số đang giữ để xem đơn liên quan.
          </p>
        </div>
        <Button onClick={() => setImportOpen(true)}>
          <Plus size={16} /> Nhập kho theo lô
        </Button>
      </div>

      <div className="flex gap-2">
        <Button size="sm" variant={tab === 'inventory' ? 'primary' : 'outline'} onClick={() => setTab('inventory')}>
          Tồn khả dụng theo SKU ({rows.length})
        </Button>
        <Button size="sm" variant={tab === 'movements' ? 'primary' : 'outline'} onClick={() => setTab('movements')}>
          Nhật ký biến động kho ({state.stockMovements.length})
        </Button>
      </div>

      {tab === 'inventory' ? (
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
                  <p className="font-bold text-slate-900">{r.product.name}</p>
                  <p className="text-xs text-slate-500">{mockStore.formatVariantConfig(r.variant)}</p>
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
                <Button size="sm" variant="outline" onClick={() => setAdjustInv(r)}>
                  Điều chỉnh
                </Button>
              ),
            },
          ]}
        />
      ) : (
        <DataTable
          rows={state.stockMovements}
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
                  {m.referenceCode && <code className="font-code font-bold">{m.referenceCode}</code>}
                  {m.unitCost !== null && (
                    <div className="text-slate-500">
                      Vốn: <MoneyText amount={m.unitCost} />
                    </div>
                  )}
                  {!m.referenceCode && m.orderId && <span className="font-code text-blue-700">Đơn DH{m.orderId}</span>}
                </div>
              ),
            },
            {
              key: 'reason',
              header: 'Lý do & Người thực hiện',
              render: m => (
                <div className="text-xs">
                  <p className="text-slate-800">{m.reason}</p>
                  <p className="text-slate-400">{m.actorName}</p>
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
          onClose={() => setImportOpen(false)}
          onSuccess={msg => toast(msg, 'success')}
        />
      )}

      {adjustInv && (
        <StockAdjustModal
          key={adjustInv.variantId}
          inv={adjustInv}
          adminId={admin.id}
          onClose={() => setAdjustInv(null)}
          onSuccess={msg => toast(msg, 'success')}
        />
      )}

      <Modal
        open={holdingModalVariantId !== null}
        onClose={() => setHoldingModalVariantId(null)}
        title={`Các đơn hàng đang giữ SKU ${holdingSku}`}
      >
        <div className="space-y-2.5 text-xs">
          {holdingOrders.length === 0 ? (
            <p className="text-slate-500">Hiện không còn đơn nào giữ SKU này.</p>
          ) : (
            holdingOrders.map(o => (
              <div key={o.id} className="flex items-center justify-between rounded-xl border border-slate-200 p-3">
                <div>
                  <strong className="font-code text-slate-900">{o.orderCode}</strong>
                  <span className="ml-2 text-slate-500">{o.recipientName}</span>
                  <div className="mt-1 flex gap-1.5">
                    <Badge tone="blue">{o.paymentMethod}</Badge>
                    <OrderStatusPill status={o.status} />
                  </div>
                </div>
                <span className="font-code font-bold text-amber-700">
                  Giữ {o.items.find(i => i.variantId === holdingModalVariantId)?.quantity ?? 0} máy
                </span>
              </div>
            ))
          )}
        </div>
      </Modal>
    </div>
  )
}
