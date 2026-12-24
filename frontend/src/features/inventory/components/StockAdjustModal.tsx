import { useState } from 'react'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { Button, ErrorBanner, Modal, SkuTag } from '../../../shared/ui'
import { adjustStockAction } from '../api'
import type { SkuInventory } from '../types'

export function StockAdjustModal({
  inv,
  adminId,
  onClose,
  onSuccess,
}: {
  inv: SkuInventory | null
  adminId: number
  onClose: () => void
  onSuccess: (msg: string) => void
}) {
  const [delta, setDelta] = useState(-1)
  const [reason, setReason] = useState('')
  const [error, setError] = useState('')

  if (!inv) return null

  const held = inv.temporaryQty + inv.confirmedQty

  const handleSubmit = async () => {
    setError('')
    try {
      await adjustStockAction(adminId, inv.variantId, Number(delta), reason)
      onSuccess(`Đã ghi nhận điều chỉnh kiểm kê (${delta > 0 ? `+${delta}` : delta}) cho SKU ${inv.sku}.`)
      onClose()
    } catch (err) {
      setError(normalizeApiError(err).message)
    }
  }

  return (
    <Modal open={Boolean(inv)} onClose={onClose} title={`Điều chỉnh kiểm kê — SKU ${inv.sku}`}>
      <div className="space-y-4 text-xs">
        <div className="rounded-xl border border-slate-200 bg-slate-50 p-3 flex flex-wrap justify-between gap-2">
          <span>SKU: <SkuTag sku={inv.sku} /></span>
          <span>Trong kho: <strong className="font-code">{inv.onHand}</strong></span>
          <span>Đang giữ: <strong className="font-code text-amber-700">{held}</strong></span>
          <span>Còn bán: <strong className="font-code text-blue-700">{inv.availableQty}</strong></span>
        </div>

        {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

        <div>
          <label className="mb-1 block font-semibold text-slate-700">Chênh lệch kiểm kê (+ tăng / − giảm) *</label>
          <input
            type="number"
            value={delta}
            onChange={e => setDelta(Number(e.target.value))}
            className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
          />
          <p className="mt-1 text-[11px] text-slate-500">
            Hệ thống chặn điều chỉnh nếu tồn mới thấp hơn tổng lượng đang giữ ({held} chiếc).
          </p>
        </div>

        <div>
          <label className="mb-1 block font-semibold text-slate-700">Lý do kiểm kê (bắt buộc) *</label>
          <textarea
            rows={2}
            value={reason}
            onChange={e => setReason(e.target.value)}
            placeholder="Ví dụ: Phát hiện 1 máy móp góc trong kho khi kiểm kê định kỳ..."
            className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
          />
        </div>

        <div className="flex justify-end gap-2">
          <Button variant="outline" onClick={onClose}>Hủy</Button>
          <Button onClick={() => void handleSubmit()}>Lưu điều chỉnh</Button>
        </div>
      </div>
    </Modal>
  )
}
