import { Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { mockStore } from '../../../shared/mock/mockStore'
import { Button, ErrorBanner, Modal } from '../../../shared/ui'
import { importStockBatchAction } from '../api'
import type { ImportBatchLine } from '../types'

export function StockImportModal({
  open,
  adminId,
  onClose,
  onSuccess,
}: {
  open: boolean
  adminId: number
  onClose: () => void
  onSuccess: (msg: string) => void
}) {
  const state = mockStore.getState()
  const activeSuppliers = state.suppliers.filter(s => s.active)
  const [supplierId, setSupplierId] = useState(activeSuppliers[0]?.id ?? 1)
  const [referenceCode, setReferenceCode] = useState('LO-2026-09')
  const [note, setNote] = useState('')
  const [lines, setLines] = useState<ImportBatchLine[]>([
    { variantId: state.variants[0]?.id ?? 101, quantity: 2, unitCost: 13_500_000 },
  ])
  const [error, setError] = useState('')

  const handleSubmit = async () => {
    setError('')
    try {
      const created = await importStockBatchAction(adminId, {
        supplierId,
        referenceCode,
        lines,
        note,
      })
      onSuccess(`Đã nhập lô ${referenceCode} (${created.length} dòng SKU) vào kho đạt chuẩn.`)
      onClose()
    } catch (err) {
      setError(normalizeApiError(err).message)
    }
  }

  return (
    <Modal open={open} onClose={onClose} title="Nhập hàng trực tiếp theo lô (IMPORT)" maxWidth="max-w-2xl">
      <div className="space-y-4 text-xs">
        <p className="text-slate-600">
          Ghi trực tiếp số máy thực nhận đạt kiểm tra theo nhà cung cấp và mã lô. Chặn nhập trùng cùng cặp (mã lô + SKU).
        </p>
        {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

        <div className="grid gap-3 sm:grid-cols-2">
          <div>
            <label className="mb-1 block font-semibold">Nhà cung cấp *</label>
            <select
              value={supplierId}
              onChange={e => setSupplierId(Number(e.target.value))}
              className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            >
              {activeSuppliers.map(s => (
                <option key={s.id} value={s.id}>
                  {s.code} — {s.name}
                </option>
              ))}
            </select>
          </div>
          <div>
            <label className="mb-1 block font-semibold">Mã lô nhập (reference_code) *</label>
            <input
              value={referenceCode}
              onChange={e => setReferenceCode(e.target.value.toUpperCase())}
              className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm uppercase"
            />
          </div>
        </div>

        <div className="space-y-2">
          <div className="flex items-center justify-between">
            <span className="font-bold text-slate-800">Danh sách SKU nhập kho</span>
            <Button
              size="sm"
              variant="outline"
              onClick={() =>
                setLines(prev => [
                  ...prev,
                  { variantId: state.variants[1]?.id ?? 102, quantity: 1, unitCost: 15_500_000 },
                ])
              }
            >
              <Plus size={13} /> Thêm dòng
            </Button>
          </div>
          {lines.map((line, idx) => (
            <div key={idx} className="grid grid-cols-12 gap-2 items-center rounded-xl border border-slate-200 p-2.5">
              <select
                value={line.variantId}
                onChange={e =>
                  setLines(prev => prev.map((l, i) => (i === idx ? { ...l, variantId: Number(e.target.value) } : l)))
                }
                className="col-span-5 rounded-lg border border-slate-300 px-2 py-1.5 font-code"
              >
                {state.variants.map(v => (
                  <option key={v.id} value={v.id}>
                    {v.sku} — {state.products.find(p => p.id === v.productId)?.name}
                  </option>
                ))}
              </select>
              <input
                type="number"
                min={1}
                value={line.quantity}
                onChange={e =>
                  setLines(prev => prev.map((l, i) => (i === idx ? { ...l, quantity: Number(e.target.value) } : l)))
                }
                placeholder="SL"
                className="col-span-2 rounded-lg border border-slate-300 px-2 py-1.5 font-code"
              />
              <input
                type="number"
                min={1}
                value={line.unitCost}
                onChange={e =>
                  setLines(prev => prev.map((l, i) => (i === idx ? { ...l, unitCost: Number(e.target.value) } : l)))
                }
                placeholder="Giá vốn"
                className="col-span-4 rounded-lg border border-slate-300 px-2 py-1.5 font-code"
              />
              <button
                type="button"
                disabled={lines.length === 1}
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
          <input value={note} onChange={e => setNote(e.target.value)} placeholder="Kiểm tra ngoại quan đạt 100%..." className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm" />
        </div>

        <div className="flex justify-end gap-2 pt-2">
          <Button variant="outline" onClick={onClose}>Hủy</Button>
          <Button onClick={() => void handleSubmit()}>Ghi nhận nhập kho</Button>
        </div>
      </div>
    </Modal>
  )
}
