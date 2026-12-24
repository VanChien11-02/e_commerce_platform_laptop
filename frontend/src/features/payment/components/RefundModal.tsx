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
  onSuccess: (msg: string) => void
}) {
  const [status, setStatus] = useState<'PENDING' | 'REFUNDED'>('REFUNDED')
  const [refundAmount, setRefundAmount] = useState(tx ? tx.refundAmount || tx.amount : 0)
  const [refundRef, setRefundRef] = useState('')
  const [note, setNote] = useState(tx?.note ?? '')
  const [error, setError] = useState('')

  if (!tx) return null

  const handleSave = async () => {
    setError('')
    try {
      await updateBankRefundAction(tx.id, adminId, {
        status,
        refundAmount: Number(refundAmount || tx.amount),
        refundReference: refundRef,
        note,
      })
      onSuccess(`Đã cập nhật trạng thái hoàn tiền (${status}) cho giao dịch ${tx.bankReference}.`)
      onClose()
    } catch (err) {
      setError(normalizeApiError(err).message)
    }
  }

  return (
    <Modal open={Boolean(tx)} onClose={onClose} title={`Hoàn tiền thủ công — ${tx.bankReference}`}>
      <div className="space-y-4 text-xs">
        <div className="rounded-xl border border-slate-200 bg-slate-50 p-3 flex justify-between">
          <span>Số tiền đã nhận:</span>
          <MoneyText amount={tx.amount} className="text-slate-900" />
        </div>
        {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

        <div className="grid grid-cols-2 gap-3">
          <div>
            <label className="mb-1 block font-semibold text-slate-700">Trạng thái hoàn</label>
            <select
              value={status}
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
              value={refundAmount || tx.amount}
              onChange={e => setRefundAmount(Number(e.target.value))}
              className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
        </div>

        {status === 'REFUNDED' && (
          <div>
            <label className="mb-1 block font-semibold text-slate-700">Mã chứng từ hoàn tiền (duy nhất) *</label>
            <input
              value={refundRef}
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
            onChange={e => setNote(e.target.value)}
            placeholder="Ví dụ: Hoàn tiền thừa / Hoàn tiền về sau khi đơn hết giữ..."
            className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
          />
        </div>

        <p className="text-[11px] text-amber-800">
          Mỗi khoản ghi có chỉ được chốt hoàn tối đa một lần. Sau khi chuyển sang REFUNDED, chứng từ sẽ bị khóa để bảo toàn đối soát.
        </p>

        <div className="flex justify-end gap-2">
          <Button variant="outline" onClick={onClose}>
            Đóng
          </Button>
          <Button onClick={() => void handleSave()}>Lưu kết quả hoàn</Button>
        </div>
      </div>
    </Modal>
  )
}
