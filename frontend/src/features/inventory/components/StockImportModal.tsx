import { Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { Button, ErrorBanner, Modal } from '../../../shared/ui'
import { importStockBatchAction } from '../api'
import type { InventorySku, Supplier } from '../types'
import {
  buildImportSelectionState,
  formatApiError,
  isAmbiguousWriteError,
  parseRequiredInt,
  type ImportDraftLine,
} from '../viewModel'

function createEmptyLine(): ImportDraftLine {
  return { variantId: '', quantity: '1', unitCost: '' }
}

export function StockImportModal({
  open,
  adminId,
  suppliers,
  inventoryRows,
  onClose,
  onSuccess,
  onSettled,
}: {
  open: boolean
  adminId: number
  suppliers: Supplier[]
  inventoryRows: InventorySku[]
  onClose: () => void
  onSuccess: (msg: string) => void
  onSettled: () => void
}) {
  const activeSuppliers = suppliers.filter(s => s.active)
  const [supplierId, setSupplierId] = useState('')
  const [referenceCode, setReferenceCode] = useState('')
  const [note, setNote] = useState('')
  const [lines, setLines] = useState<ImportDraftLine[]>([createEmptyLine()])
  const [error, setError] = useState('')
  const [submitting, setSubmitting] = useState(false)

  const selection = buildImportSelectionState(suppliers, inventoryRows, supplierId, lines)
  const canSubmit = !submitting && activeSuppliers.length > 0 && inventoryRows.length > 0

  const handleSubmit = async () => {
    if (!canSubmit) return
    setError('')

    if (!selection.supplierId) {
      setError('Vui lòng chọn nhà cung cấp đang hoạt động.')
      return
    }
    const parsedSupplierId = parseRequiredInt(selection.supplierId, 'Nhà cung cấp', {
      min: 1,
      max: Number.MAX_SAFE_INTEGER,
    })
    if (!parsedSupplierId.ok) {
      setError(parsedSupplierId.error)
      return
    }

    const trimmedRef = referenceCode.trim().toUpperCase()
    if (!trimmedRef) {
      setError('Mã lô nhập không được để trống.')
      return
    }
    if (trimmedRef.length > 40) {
      setError('Mã lô nhập tối đa 40 ký tự.')
      return
    }

    const parsedLines: Array<{ variantId: number; quantity: number; unitCost: number }> = []
    for (let i = 0; i < selection.lines.length; i++) {
      const line = selection.lines[i]
      const rowLabel = `Dòng ${i + 1}`
      if (!line.variantId) {
        setError(`${rowLabel}: Vui lòng chọn SKU.`)
        return
      }
      const variantId = parseRequiredInt(line.variantId, `${rowLabel} (SKU)`, {
        min: 1,
        max: Number.MAX_SAFE_INTEGER,
      })
      if (!variantId.ok) {
        setError(variantId.error)
        return
      }
      const quantity = parseRequiredInt(line.quantity, `${rowLabel} (Số lượng)`, { min: 1 })
      if (!quantity.ok) {
        setError(quantity.error)
        return
      }
      const unitCost = parseRequiredInt(line.unitCost, `${rowLabel} (Giá vốn)`, {
        min: 1,
        max: Number.MAX_SAFE_INTEGER,
      })
      if (!unitCost.ok) {
        setError(unitCost.error)
        return
      }
      parsedLines.push({
        variantId: variantId.value,
        quantity: quantity.value,
        unitCost: unitCost.value,
      })
    }

    setSubmitting(true)
    try {
      const res = await importStockBatchAction(adminId, {
        supplierId: parsedSupplierId.value,
        referenceCode: trimmedRef,
        lines: parsedLines,
        note,
      })
      if (res.replayed) {
        onSuccess(`Lô ${res.referenceCode} trùng khớp đã được ghi nhận trước đó — không cộng tồn lần hai.`)
      } else {
        onSuccess(`Đã nhập lô ${res.referenceCode} (${res.movements.length} dòng SKU) vào kho đạt chuẩn.`)
      }
      onClose()
    } catch (err) {
      if (isAmbiguousWriteError(err)) {
        // Giữ modal mở và không reset form để admin gửi lại đúng nội dung cũ (backend tự nhận replay idempotent).
        setError(
          'Không nhận được phản hồi chắc chắn từ máy chủ. Giữ nguyên phiếu này và bấm gửi lại — nếu lô đã được ghi trước đó, hệ thống sẽ trả kết quả cũ mà không cộng tồn lần hai.',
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
    <Modal
      open={open}
      onClose={() => !submitting && onClose()}
      title="Nhập hàng trực tiếp theo lô (IMPORT)"
      maxWidth="max-w-2xl"
    >
      <div className="space-y-4 text-xs">
        <p className="text-slate-600">
          Ghi trực tiếp số máy thực nhận đạt kiểm tra theo nhà cung cấp và mã lô. Gửi lặp cùng mã lô và cùng nội dung sẽ
          không cộng tồn lần hai; cùng mã lô nhưng khác nội dung sẽ bị chặn (409).
        </p>

        {activeSuppliers.length === 0 && (
          <ErrorBanner message="Chưa có nhà cung cấp đang hoạt động. Vui lòng tạo hoặc kích hoạt nhà cung cấp trước khi nhập kho." />
        )}
        {inventoryRows.length === 0 && (
          <ErrorBanner message="Chưa có SKU nào trong hệ thống để nhập kho." />
        )}
        {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

        <div className="grid gap-3 sm:grid-cols-2">
          <div>
            <label className="mb-1 block font-semibold">Nhà cung cấp *</label>
            <select
              value={selection.supplierId}
              disabled={submitting || activeSuppliers.length === 0}
              onChange={e => setSupplierId(e.target.value)}
              className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
            >
              <option value="">Chọn nhà cung cấp…</option>
              {activeSuppliers.map(s => (
                <option key={s.id} value={String(s.id)}>
                  {s.code} — {s.name}
                </option>
              ))}
            </select>
          </div>
          <div>
            <label className="mb-1 block font-semibold">Mã lô nhập (reference_code) *</label>
            <input
              value={referenceCode}
              maxLength={40}
              disabled={submitting}
              onChange={e => setReferenceCode(e.target.value.toUpperCase())}
              placeholder="LO-2026-09"
              className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm uppercase disabled:bg-slate-100"
            />
          </div>
        </div>

        <div className="space-y-2">
          <div className="flex items-center justify-between">
            <span className="font-bold text-slate-800">Danh sách SKU nhập kho</span>
            <Button
              size="sm"
              variant="outline"
              disabled={submitting || inventoryRows.length === 0}
              onClick={() => setLines(prev => [...prev, createEmptyLine()])}
            >
              <Plus size={13} /> Thêm dòng
            </Button>
          </div>
          {selection.lines.map((line, idx) => (
            <div key={idx} className="grid grid-cols-12 gap-2 items-center rounded-xl border border-slate-200 p-2.5">
              <select
                value={line.variantId}
                disabled={submitting || inventoryRows.length === 0}
                onChange={e =>
                  setLines(prev => prev.map((l, i) => (i === idx ? { ...l, variantId: e.target.value } : l)))
                }
                className="col-span-5 rounded-lg border border-slate-300 px-2 py-1.5 font-code disabled:bg-slate-100"
              >
                <option value="">Chọn SKU…</option>
                {inventoryRows.map(r => (
                  <option key={r.variantId} value={String(r.variantId)}>
                    {r.sku} — {r.productName}
                  </option>
                ))}
              </select>
              <input
                type="text"
                inputMode="numeric"
                value={line.quantity}
                disabled={submitting}
                onChange={e =>
                  setLines(prev => prev.map((l, i) => (i === idx ? { ...l, quantity: e.target.value } : l)))
                }
                placeholder="SL"
                className="col-span-2 rounded-lg border border-slate-300 px-2 py-1.5 font-code disabled:bg-slate-100"
              />
              <input
                type="text"
                inputMode="numeric"
                value={line.unitCost}
                disabled={submitting}
                onChange={e =>
                  setLines(prev => prev.map((l, i) => (i === idx ? { ...l, unitCost: e.target.value } : l)))
                }
                placeholder="Giá vốn (VND)"
                className="col-span-4 rounded-lg border border-slate-300 px-2 py-1.5 font-code disabled:bg-slate-100"
              />
              <button
                type="button"
                disabled={submitting || lines.length === 1}
                onClick={() => setLines(prev => prev.filter((_, i) => i !== idx))}
                className="col-span-1 flex justify-center text-slate-400 hover:text-rose-600 disabled:opacity-30 cursor-pointer"
              >
                <Trash2 size={15} />
              </button>
            </div>
          ))}
        </div>

        <div>
          <label className="mb-1 block font-semibold">Ghi chú phiếu nhập</label>
          <input
            value={note}
            disabled={submitting}
            onChange={e => setNote(e.target.value)}
            placeholder="Kiểm tra ngoại quan đạt 100%..."
            className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
          />
        </div>

        <div className="flex justify-end gap-2 pt-2">
          <Button variant="outline" disabled={submitting} onClick={onClose}>
            Hủy
          </Button>
          <Button disabled={!canSubmit} onClick={() => void handleSubmit()}>
            {submitting ? 'Đang ghi nhận...' : 'Ghi nhận nhập kho'}
          </Button>
        </div>
      </div>
    </Modal>
  )
}
