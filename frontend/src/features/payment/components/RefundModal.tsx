import { useState } from 'react'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { Button, ErrorBanner, Modal, MoneyText } from '../../../shared/ui'
import { updateBankRefundAction } from '../api'
import type { BankTransaction } from '../types'

export function RefundModal({
  tx,
  adminId,
  onClose,
  onSuccess,
}: {
  tx: BankTransaction | null
  adminId: number
  onClose: () => void
  onSuccess: (updated: BankTransaction) => Promise<void> | void
}) {
  const [status, setStatus] = useState<'PENDING' | 'REFUNDED'>('REFUNDED')
  const [refundAmount, setRefundAmount] = useState<string>(tx ? String(tx.refundAmount || tx.amount) : '0')
  const [refundRef, setRefundRef] = useState(tx?.refundReference ?? '')
  const [note, setNote] = useState(tx?.note ?? '')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')

  if (!tx) return null

  const handleSave = async () => {
    if (submitting) return
    setError('')
    const parsedAmount = Number(refundAmount)
    if (!Number.isFinite(parsedAmount) || parsedAmount <= 0 || parsedAmount > tx.amount) {
      setError('Số tiền hoàn phải lớn hơn 0 và không vượt số tiền đã nhận.')
      return
    }
    if (status === 'REFUNDED' && !refundRef.trim()) {
      setError('Vui lòng nhập mã chứng từ hoàn tiền để chốt trạng thái Đã hoàn.')
      return
    }
    setSubmitting(true)
    try {
      const updated = await updateBankRefundAction(tx.id, adminId, {
        status,
        refundAmount: parsedAmount,
        refundReference: status === 'REFUNDED' ? refundRef.trim().toUpperCase() : undefined,
        note,
      })
      await onSuccess(updated)
      onClose()
    } catch (err) {
      setError(normalizeApiError(err).message)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Modal open={Boolean(tx)} onClose={onClose} title={`Hoàn tiền thủ công — ${tx.bankReference}`}>
      <div className="space-y-4 text-xs">
        <div className="rounded-xl border border-slate-200 bg-slate-50 p-3 flex flex-wrap justify-between gap-2">
          <span>Số tiền đã nhận:</span>
          <MoneyText amount={tx.amount} className="text-slate-900" />
        </div>
        {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

        <div className="grid grid-cols-2 gap-3">
          <div>
            <label className="mb-1 block font-semibold text-slate-700">Trạng thái hoàn</label>
            <select
              value={status}
              disabled={submitting}
              onChange={e => setStatus(e.target.value as 'PENDING' | 'REFUNDED')}
              className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            >
              <option value="PENDING">Đánh dấu Chờ hoàn (PENDING)</option>
              <option value="REFUNDED">Chốt Đã hoàn (REFUNDED)</option>
            </select>
          </div>
          <div>
            <label className="mb-1 block font-semibold text-slate-700">Số tiền hoàn (VND)</label>
            <input
              type="number"
              max={tx.amount}
              value={refundAmount}
              disabled={submitting}
              onChange={e => setRefundAmount(e.target.value)}
              className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
        </div>

        {status === 'REFUNDED' && (
          <div>
            <label className="mb-1 block font-semibold text-slate-700">Mã chứng từ hoàn tiền (duy nhất) *</label>
            <input
              value={refundRef}
              disabled={submitting}
              onChange={e => setRefundRef(e.target.value.toUpperCase())}
              placeholder="REFUND-1042"
              className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm uppercase"
            />
          </div>
        )}

        <div>
          <label className="mb-1 block font-semibold text-slate-700">Ghi chú đối soát</label>
          <textarea
            rows={2}
            value={note}
            disabled={submitting}
            onChange={e => setNote(e.target.value)}
            placeholder="Ví dụ: Hoàn tiền thừa / Hoàn tiền về sau khi đơn hết giữ..."
            className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
          />
        </div>

        <p className="text-[11px] text-amber-800">
          Mỗi khoản ghi có chỉ được chốt hoàn tối đa một lần. Sau khi chuyển sang REFUNDED, chứng từ sẽ bị khóa để bảo
          toàn đối soát.
        </p>

        <div className="flex justify-end gap-2">
          <Button variant="outline" disabled={submitting} onClick={onClose}>
            Đóng
          </Button>
          <Button disabled={submitting} onClick={() => void handleSave()}>
            {submitting ? 'Đang lưu…' : 'Lưu kết quả hoàn'}
          </Button>
        </div>
      </div>
    </Modal>
  )
}
