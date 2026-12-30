import { useState } from 'react'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { Button, ErrorBanner, Modal, MoneyText, SkuTag } from '../../../shared/ui'
import { recordBankTransactionAction, verifyQrOrderAction } from '../api'
import { resolveDefaultCreditedAtIso } from '../paymentViewModel'
import type { BankTransaction, QrOrderQueueItem, VerifyQrOrderResult } from '../types'

export function BankMatchModal({
  order,
  unmatchedTxs,
  adminId,
  defaultReceivingAccount,
  useMockClock,
  onClose,
  onDataChanged,
  onVerified,
}: {
  order: QrOrderQueueItem | null
  unmatchedTxs: BankTransaction[]
  adminId: number
  defaultReceivingAccount: string
  useMockClock: boolean
  onClose: () => void
  onDataChanged: () => Promise<void>
  onVerified: (result: VerifyQrOrderResult) => void
}) {
  const remainingDue = order
    ? Math.max(0, order.totalDue - (order.money.received - order.money.refundPending - order.money.refunded))
    : 0
  const [mode, setMode] = useState<'new' | 'existing'>('new')
  const [receivingAccount, setReceivingAccount] = useState(defaultReceivingAccount)
  const [bankRef, setBankRef] = useState('')
  const [amount, setAmount] = useState<string>(order ? String(remainingDue || order.totalDue) : '0')
  const [content, setContent] = useState(order?.transferCode ?? '')
  const [note, setNote] = useState('')
  const [selectedTxIds, setSelectedTxIds] = useState<number[]>([])
  const [createdTx, setCreatedTx] = useState<{ id: number; bankReference: string } | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')

  if (!order) return null

  const matchableTxs = unmatchedTxs.filter(tx => tx.status === 'UNMATCHED' && tx.refundStatus === 'NONE')

  const handleClose = () => {
    if (submitting) return
    onClose()
  }

  const handleSubmit = async () => {
    if (submitting) return
    setError('')
    setSubmitting(true)
    try {
      let result: VerifyQrOrderResult
      if (mode === 'new') {
        let txId = createdTx?.id ?? null
        if (txId === null) {
          const parsedAmount = Number(amount)
          if (!receivingAccount.trim()) {
            setError('Vui lòng nhập tài khoản nhận.')
            return
          }
          if (!bankRef.trim()) {
            setError('Vui lòng nhập mã giao dịch ngân hàng.')
            return
          }
          if (!Number.isInteger(parsedAmount) || parsedAmount <= 0) {
            setError('Số tiền thực nhận phải là số nguyên VND lớn hơn 0.')
            return
          }
          const tx = await recordBankTransactionAction(adminId, {
            receivingAccount,
            bankReference: bankRef,
            amount: parsedAmount,
            creditedAt: resolveDefaultCreditedAtIso(useMockClock),
            content,
            note,
          })
          txId = tx.id
          setCreatedTx({ id: tx.id, bankReference: tx.bankReference })
          await onDataChanged()
        }
        result = await verifyQrOrderAction(order.orderId, [txId], adminId)
      } else {
        if (selectedTxIds.length === 0) {
          setError('Vui lòng chọn ít nhất một giao dịch ngân hàng chưa khớp.')
          return
        }
        result = await verifyQrOrderAction(order.orderId, selectedTxIds, adminId)
      }
      await onDataChanged()
      onVerified(result)
      onClose()
    } catch (err) {
      setError(normalizeApiError(err).message)
    } finally {
      setSubmitting(false)
    }
  }

  const fieldsLocked = submitting || createdTx !== null

  return (
    <Modal open={Boolean(order)} onClose={handleClose} title={`Đối chiếu giao dịch ngân hàng — ${order.orderCode}`}>
      <div className="space-y-4 text-xs">
        <div className="rounded-xl border border-blue-200 bg-blue-50/70 p-3 flex flex-wrap items-center justify-between gap-2">
          <div>
            Nội dung dự kiến: <SkuTag sku={order.transferCode ?? '—'} />
          </div>
          <div className="flex flex-wrap items-center gap-3">
            <span>
              Tổng đơn: <MoneyText amount={order.totalDue} className="text-blue-700" />
            </span>
            {order.money.received > 0 && (
              <span>
                Đã đối chiếu: <MoneyText amount={order.money.received} className="text-emerald-700" />
              </span>
            )}
          </div>
        </div>

        {createdTx && (
          <div className="rounded-xl border border-amber-200 bg-amber-50 p-3 text-amber-950">
            Khoản ghi có <code className="font-code font-bold">{createdTx.bankReference}</code> (#{createdTx.id}) đã
            được lưu ở trạng thái <strong>UNMATCHED</strong>. Bấm <strong>Xác nhận đối chiếu</strong> để thử khớp lại
            khoản này hoặc chuyển sang tab <strong>Chọn GD chưa khớp</strong>.
          </div>
        )}

        {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

        <div className="flex gap-2">
          <Button
            size="sm"
            variant={mode === 'new' ? 'primary' : 'outline'}
            disabled={submitting}
            onClick={() => setMode('new')}
          >
            Nhập mới từ bảng kê mẫu
          </Button>
          <Button
            size="sm"
            variant={mode === 'existing' ? 'primary' : 'outline'}
            disabled={submitting}
            onClick={() => setMode('existing')}
          >
            Chọn GD chưa khớp ({matchableTxs.length})
          </Button>
        </div>

        {mode === 'new' ? (
          <div className="space-y-3">
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="mb-1 block font-semibold text-slate-700">Tài khoản nhận *</label>
                <input
                  value={receivingAccount}
                  onChange={e => setReceivingAccount(e.target.value)}
                  disabled={fieldsLocked}
                  className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
                />
              </div>
              <div>
                <label className="mb-1 block font-semibold text-slate-700">Mã giao dịch ngân hàng *</label>
                <input
                  value={bankRef}
                  onChange={e => setBankRef(e.target.value.toUpperCase())}
                  disabled={fieldsLocked}
                  placeholder="BANK01"
                  className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm uppercase disabled:bg-slate-100"
                />
              </div>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="mb-1 block font-semibold text-slate-700">Số tiền thực nhận (VND) *</label>
                <input
                  type="number"
                  step={1}
                  min={1}
                  value={amount}
                  onChange={e => setAmount(e.target.value)}
                  disabled={fieldsLocked}
                  className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
                />
              </div>
              <div>
                <label className="mb-1 block font-semibold text-slate-700">Nội dung ghi có</label>
                <input
                  value={content}
                  onChange={e => setContent(e.target.value)}
                  disabled={fieldsLocked}
                  className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
                />
              </div>
            </div>
            <div>
              <label className="mb-1 block font-semibold text-slate-700">Ghi chú bảng kê (tùy chọn)</label>
              <input
                value={note}
                onChange={e => setNote(e.target.value)}
                disabled={fieldsLocked}
                placeholder="Ví dụ: Đối chiếu sao kê VCB sáng nay"
                className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm disabled:bg-slate-100"
              />
            </div>
            <p className="text-[11px] text-slate-500">
              Lưu ý: Chỉ đối chiếu trực tiếp từ bảng kê ghi có trên tài khoản cửa hàng, tuyệt đối không duyệt chỉ dựa
              vào ảnh chụp biên lai.
            </p>
          </div>
        ) : (
          <div className="space-y-2 max-h-52 overflow-y-auto">
            {matchableTxs.length === 0 ? (
              <p className="text-slate-500 py-4 text-center">Chưa có giao dịch UNMATCHED hợp lệ nào.</p>
            ) : (
              matchableTxs.map(tx => {
                const checked = selectedTxIds.includes(tx.id)
                return (
                  <label
                    key={tx.id}
                    className={`flex items-center justify-between gap-2 rounded-xl border p-3 cursor-pointer ${
                      checked ? 'border-blue-600 bg-blue-50/70' : 'border-slate-200'
                    }`}
                  >
                    <div className="flex items-center gap-2">
                      <input
                        type="checkbox"
                        checked={checked}
                        disabled={submitting}
                        onChange={() =>
                          setSelectedTxIds(prev => (checked ? prev.filter(x => x !== tx.id) : [...prev, tx.id]))
                        }
                      />
                      <div>
                        <code className="font-code font-bold">{tx.bankReference}</code>
                        <p className="text-[11px] text-slate-500">{tx.content || '—'}</p>
                      </div>
                    </div>
                    <MoneyText amount={tx.amount} className="text-blue-700" />
                  </label>
                )
              })
            )}
          </div>
        )}

        <div className="flex justify-end gap-2 pt-2">
          <Button variant="outline" disabled={submitting} onClick={handleClose}>
            Hủy
          </Button>
          <Button disabled={submitting} onClick={() => void handleSubmit()}>
            {submitting ? 'Đang đối chiếu…' : createdTx ? 'Thử đối chiếu lại' : 'Xác nhận đối chiếu'}
          </Button>
        </div>
      </div>
    </Modal>
  )
}
