import { CheckCircle2, TicketPercent, X } from 'lucide-react'
import { useState } from 'react'
import { Button, MoneyText } from '../../../shared/ui'
import { checkVoucherPreview } from '../api'
import type { VoucherPreviewResult } from '../types'

const QUICK_CODES = ['LAP300', 'SV10', 'HETLUOT']

/**
 * TV2 · Khối nhập và kiểm tra điều kiện mã ưu đãi (áp dụng tối đa 1 mã / đơn).
 */
export function VoucherInput({
  userId,
  subtotal,
  applied,
  onApply,
}: {
  userId: number
  subtotal: number
  applied: VoucherPreviewResult | null
  onApply: (result: VoucherPreviewResult | null) => void
}) {
  const [code, setCode] = useState(applied?.voucher?.code ?? '')
  const [feedback, setFeedback] = useState('')

  const handleTest = async (rawCode: string) => {
    setFeedback('')
    const res = await checkVoucherPreview(rawCode, userId, subtotal)
    if (!res.valid) {
      setFeedback(res.reason ?? 'Mã ưu đãi không hợp lệ.')
      onApply(null)
    } else {
      setCode(res.voucher?.code ?? rawCode)
      onApply(res)
    }
  }

  return (
    <div className="space-y-2.5 rounded-xl border border-slate-200 bg-slate-50/70 p-4">
      <div className="flex items-center justify-between text-xs">
        <span className="inline-flex items-center gap-1.5 font-bold text-slate-900">
          <TicketPercent size={15} className="text-blue-600" /> Mã giảm giá (tối đa 1 mã / đơn)
        </span>
        <div className="flex gap-1">
          {QUICK_CODES.map(c => (
            <button
              key={c}
              type="button"
              onClick={() => {
                setCode(c)
                void handleTest(c)
              }}
              className="font-code rounded border border-slate-300 bg-white px-1.5 py-0.5 text-[10px] font-bold text-slate-700 hover:border-blue-500 hover:text-blue-700 cursor-pointer"
            >
              {c}
            </button>
          ))}
        </div>
      </div>

      <div className="flex gap-2">
        <input
          value={code}
          onChange={e => setCode(e.target.value.toUpperCase())}
          placeholder="Nhập mã ưu đãi (vd: LAP300)"
          className="font-code flex-1 rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs font-semibold uppercase focus:border-blue-500 focus:outline-none"
        />
        <Button size="sm" onClick={() => void handleTest(code)}>
          Áp dụng
        </Button>
      </div>

      {applied?.valid && applied.voucher && (
        <div className="flex items-center justify-between rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-xs text-emerald-900">
          <span className="flex items-center gap-1.5">
            <CheckCircle2 size={14} className="text-emerald-600" />
            Đã áp <strong className="font-code">{applied.voucher.code}</strong>: giảm{' '}
            <MoneyText amount={applied.discountAmount} className="text-emerald-700" />
          </span>
          <button
            type="button"
            onClick={() => {
              setCode('')
              setFeedback('')
              onApply(null)
            }}
            className="text-slate-500 hover:text-rose-600 cursor-pointer"
            aria-label="Gỡ mã"
          >
            <X size={14} />
          </button>
        </div>
      )}

      {feedback && <p className="text-xs font-semibold text-rose-600">{feedback}</p>}
    </div>
  )
}
