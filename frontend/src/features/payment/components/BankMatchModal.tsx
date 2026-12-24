import { useState } from 'react'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { STORE_BANK_INFO } from '../../../shared/mock/seedData'
import { Button, ErrorBanner, Modal, MoneyText, SkuTag } from '../../../shared/ui'
import { getVnNow } from '../../../shared/utils/vnClock'
import { recordBankTransactionAction, verifyQrOrderAction } from '../api'
import type { BankTransaction, Order } from '../types'

export function BankMatchModal({
  order,
  unmatchedTxs,
  adminId,
  onClose,
  onSuccess,
}: {
  order: Order | null
  unmatchedTxs: BankTransaction[]
  adminId: number
  onClose: () => void
  onSuccess: (msg: string) => void
}) {
  const [mode, setMode] = useState<'new' | 'existing'>('new')
  const [bankRef, setBankRef] = useState('BANK01')
  const [amount, setAmount] = useState(order?.totalDue ?? 0)
  const [content, setContent] = useState(order?.transferCode ?? '')
  const [selectedTxIds, setSelectedTxIds] = useState<number[]>([])
  const [error, setError] = useState('')

  if (!order) return null

  const effectiveAmount = amount || order.totalDue
  const effectiveContent = content || order.transferCode || ''

  const handleSubmit = async () => {
    setError('')
    try {
      if (mode === 'new') {
        const tx = await recordBankTransactionAction(adminId, {
          receivingAccount: STORE_BANK_INFO.receivingAccount,
          bankReference: bankRef,
          amount: Number(effectiveAmount),
          creditedAt: getVnNow().toISOString(),
          content: effectiveContent,
        })
        await verifyQrOrderAction(order.id, [tx.id], adminId)
        onSuccess(`Đã ghi nhận ${tx.bankReference} và duyệt thanh toán cho đơn ${order.orderCode}.`)
      } else {
        await verifyQrOrderAction(order.id, selectedTxIds, adminId)
        onSuccess(`Đã đối chiếu khoản thu và duyệt đơn ${order.orderCode}.`)
      }
      onClose()
    } catch (err) {
      setError(normalizeApiError(err).message)
    }
  }

  return (
    <Modal open={Boolean(order)} onClose={onClose} title={`Đối chiếu giao dịch ngân hàng — ${order.orderCode}`}>
      <div className="space-y-4 text-xs">
        <div className="rounded-xl border border-blue-200 bg-blue-50/70 p-3 flex flex-wrap items-center justify-between gap-2">
          <div>
            Nội dung dự kiến: <SkuTag sku={order.transferCode ?? '—'} />
          </div>
          <div>
            Tổng cần thu: <MoneyText amount={order.totalDue} className="text-blue-700" />
          </div>
        </div>

        {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

        <div className="flex gap-2">
          <Button size="sm" variant={mode === 'new' ? 'primary' : 'outline'} onClick={() => setMode('new')}>
            Nhập mới từ bảng kê mẫu
          </Button>
          <Button size="sm" variant={mode === 'existing' ? 'primary' : 'outline'} onClick={() => setMode('existing')}>
            Chọn GD chưa khớp ({unmatchedTxs.length})
          </Button>
        </div>

        {mode === 'new' ? (
          <div className="space-y-3">
            <div>
              <label className="mb-1 block font-semibold text-slate-700">Mã giao dịch ngân hàng (duy nhất) *</label>
              <input
                value={bankRef}
                onChange={e => setBankRef(e.target.value.toUpperCase())}
                placeholder="BANK01"
                className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm uppercase"
              />
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div>
                <label className="mb-1 block font-semibold text-slate-700">Số tiền thực nhận (VND) *</label>
                <input
                  type="number"
                  value={effectiveAmount}
                  onChange={e => setAmount(Number(e.target.value))}
                  className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                />
              </div>
              <div>
                <label className="mb-1 block font-semibold text-slate-700">Nội dung ghi có</label>
                <input
                  value={effectiveContent}
                  onChange={e => setContent(e.target.value)}
                  className="font-code w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                />
              </div>
            </div>
            <p className="text-[11px] text-slate-500">
              Lưu ý: Chỉ đối chiếu trực tiếp từ bảng kê ghi có trên tài khoản cửa hàng, tuyệt đối không duyệt chỉ dựa vào ảnh chụp biên lai.
            </p>
          </div>
        ) : (
          <div className="space-y-2 max-h-52 overflow-y-auto">
            {unmatchedTxs.length === 0 ? (
              <p className="text-slate-500 py-4 text-center">Chưa có giao dịch UNMATCHED nào.</p>
            ) : (
              unmatchedTxs.map(tx => {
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
                        onChange={() =>
                          setSelectedTxIds(prev =>
                            checked ? prev.filter(x => x !== tx.id) : [...prev, tx.id],
                          )
                        }
                      />
                      <div>
                        <code className="font-code font-bold">{tx.bankReference}</code>
                        <p className="text-[11px] text-slate-500">{tx.content}</p>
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
          <Button variant="outline" onClick={onClose}>
            Hủy
          </Button>
          <Button onClick={() => void handleSubmit()}>Xác nhận đối chiếu</Button>
        </div>
      </div>
    </Modal>
  )
}
