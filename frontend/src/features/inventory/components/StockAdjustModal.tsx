import { useState } from 'react'
import { Button, ErrorBanner, Modal, SkuTag } from '../../../shared/ui'
import { adjustStockAction } from '../api'
import type { InventorySku } from '../types'
import { formatApiError, isAmbiguousWriteError, parseRequiredInt, resolveAdjustTarget } from '../viewModel'

export function StockAdjustModal({
  variantId,
  inventoryRows,
  adminId,
  onClose,
  onSuccess,
  onSettled,
}: {
  variantId: number | null
  inventoryRows: InventorySku[]
  adminId: number
  onClose: () => void
  onSuccess: (msg: string) => void
  onSettled: () => void
}) {
  const [deltaText, setDeltaText] = useState('-1')
  const [reason, setReason] = useState('')
  const [error, setError] = useState('')
  const [submitting, setSubmitting] = useState(false)

  const inv = resolveAdjustTarget(inventoryRows, variantId)
  if (!inv) return null

  const held = inv.temporaryQty + inv.confirmedQty

  const handleSubmit = async () => {
    if (submitting) return
    setError('')

    const parsedDelta = parseRequiredInt(deltaText, 'Chênh lệch kiểm kê', { nonZero: true })
    if (!parsedDelta.ok) {
      setError(parsedDelta.error)
      return
    }
    const trimmedReason = reason.trim()
    if (!trimmedReason) {
      setError('Lý do kiểm kê không được để trống.')
      return
    }

    setSubmitting(true)
    try {
      await adjustStockAction(adminId, inv.variantId, parsedDelta.value, trimmedReason)
      onSuccess(
        `Đã ghi nhận điều chỉnh kiểm kê (${parsedDelta.value > 0 ? `+${parsedDelta.value}` : parsedDelta.value}) cho SKU ${inv.sku}.`,
      )
      onClose()
    } catch (err) {
      if (isAmbiguousWriteError(err)) {
        setError(
          'Không nhận được phản hồi chắc chắn từ máy chủ. Vì kiểm kê không chống trùng tự động, hãy kiểm tra tab Nhật ký biến động trước khi bấm lại.',
        )
      } else {
        setError(formatApiError(err))
      }
    } finally {
      setSubmitting(false)
      onSettled()
    }
  }

  return (
    <Modal open={Boolean(inv)} onClose={() => !submitting && onClose()} title={`Điều chỉnh kiểm kê — SKU ${inv.sku}`}>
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
            type="text"
            inputMode="numeric"
            value={deltaText}
            disabled={submitting}
            onChange={e => setDeltaText(e.target.value)}
            placeholder="Ví dụ: -1 hoặc 2"
            className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
          />
          <p className="mt-1 text-[11px] text-slate-500">
            Hệ thống chặn giảm nếu tồn mới thấp hơn tổng lượng đang giữ ({held} chiếc). Tăng kho luôn được phép.
          </p>
        </div>

        <div>
          <label className="mb-1 block font-semibold text-slate-700">Lý do kiểm kê (bắt buộc) *</label>
          <textarea
            rows={2}
            value={reason}
            disabled={submitting}
            onChange={e => setReason(e.target.value)}
            placeholder="Ví dụ: Phát hiện 1 máy móp góc trong kho khi kiểm kê định kỳ..."
            className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
          />
        </div>

        <div className="flex justify-end gap-2">
          <Button variant="outline" disabled={submitting} onClick={onClose}>
            Hủy
          </Button>
          <Button disabled={submitting} onClick={() => void handleSubmit()}>
            {submitting ? 'Đang lưu...' : 'Lưu điều chỉnh'}
          </Button>
        </div>
      </div>
    </Modal>
  )
}
