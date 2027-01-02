import { CheckCircle2, Clock, Copy, ShieldAlert } from 'lucide-react'
import { STORE_BANK_INFO } from '../../../shared/mock/seedData'
import { Badge, Button, Card, MoneyText, SkuTag, useToast } from '../../../shared/ui'
import { formatDateTimeVN, formatTimeVN } from '../../../shared/utils/format'
import { getVnNow } from '../../../shared/utils/vnClock'
import type { Order } from '../types'

function formatRemaining(targetIso: string | null, now: Date): string {
  if (!targetIso) return '00:00'
  const diffSec = Math.max(0, Math.floor((new Date(targetIso).getTime() - now.getTime()) / 1000))
  const mm = String(Math.floor(diffSec / 60)).padStart(2, '0')
  const ss = String(diffSec % 60).padStart(2, '0')
  return `${mm}:${ss}`
}

export function DemoQrGraphic({ seed }: { seed: string }) {
  // Deterministic decorative QR matrix for offline demo (no real banking transfer)
  const cells: Array<{ x: number; y: number }> = []
  let hash = 7
  for (let i = 0; i < seed.length; i++) hash = (hash * 31 + seed.charCodeAt(i)) % 9973
  for (let y = 0; y < 15; y++) {
    for (let x = 0; x < 15; x++) {
      const inFinder =
        (x < 5 && y < 5) || (x >= 10 && y < 5) || (x < 5 && y >= 10)
      if (inFinder) continue
      if (((x * 17 + y * 29 + hash) % 7) < 3) {
        cells.push({ x, y })
      }
    }
  }
  return (
    <svg viewBox="0 0 170 170" className="h-44 w-44 rounded-xl border border-slate-200 bg-white p-2.5 shadow-xs" aria-label="Mã QR chuyển khoản minh họa">
      <rect width="170" height="170" fill="#ffffff" />
      {[
        [10, 10],
        [110, 10],
        [10, 110],
      ].map(([ox, oy], idx) => (
        <g key={idx}>
          <rect x={ox} y={oy} width="50" height="50" rx="6" fill="#081224" />
          <rect x={ox + 7} y={oy + 7} width="36" height="36" rx="3" fill="#ffffff" />
          <rect x={ox + 14} y={oy + 14} width="22" height="22" rx="2" fill="#2563eb" />
        </g>
      ))}
      {cells.map((c, idx) => (
        <rect key={idx} x={10 + c.x * 10} y={10 + c.y * 10} width="8" height="8" rx="1.5" fill="#081224" />
      ))}
    </svg>
  )
}

export function QrPaymentPanel({
  order,
  onReportTransferred,
  onCancelUnpaid,
}: {
  order: Order
  onReportTransferred: () => void
  onCancelUnpaid: () => void
}) {
  const { toast } = useToast()
  const now = getVnNow()

  const payByPassed = Boolean(order.payBy && now.getTime() >= new Date(order.payBy).getTime())
  const holdPassed = Boolean(order.holdUntil && now.getTime() >= new Date(order.holdUntil).getTime())

  const isConfirmedPaid = order.paymentStatus === 'PAID' && order.status !== 'CANCELLED'
  const isExpired = order.paymentStatus === 'EXPIRED' || (order.status === 'CANCELLED' && !isConfirmedPaid) || (order.status === 'PENDING' && holdPassed)
  const isReviewRequired = !isConfirmedPaid && !isExpired && order.paymentStatus === 'REVIEW_REQUIRED'
  const isWaitingVerification = !isConfirmedPaid && !isExpired && !isReviewRequired && (Boolean(order.reportedAt) || payByPassed)
  const isWaitingTransfer = !isConfirmedPaid && !isExpired && !isReviewRequired && !isWaitingVerification

  const copy = (text: string, label: string) => {
    void navigator.clipboard?.writeText(text)
    toast(`Đã sao chép ${label}: ${text}`, 'success')
  }

  return (
    <div className="space-y-5">
      {isConfirmedPaid && (
        <Card className="border-emerald-200 bg-emerald-50/70 p-6 space-y-2">
          <div className="flex items-center gap-2 text-emerald-800 font-extrabold text-lg">
            <CheckCircle2 size={22} /> Đã xác nhận thanh toán QR
          </div>
          <p className="text-sm text-emerald-950">
            Đã nhận <MoneyText amount={order.totalDue} className="text-emerald-800" />. Đơn đang được chuẩn bị. Khi nhận
            máy bạn <strong>không cần trả thêm</strong> (thu hộ COD: 0 đ).
          </p>
        </Card>
      )}

      {isExpired && (
        <Card className="border-rose-200 bg-rose-50/80 p-6 space-y-2">
          <div className="flex items-center gap-2 text-rose-800 font-extrabold text-lg">
            <ShieldAlert size={22} /> Đã hết hạn giữ hàng
          </div>
          <p className="text-sm text-rose-950">
            Cửa hàng không còn giữ máy cho đơn này. Nếu bạn đã chuyển tiền, vui lòng liên hệ{' '}
            <strong>{STORE_BANK_INFO.supportPhone}</strong> kèm mã đơn <code className="font-code font-bold">{order.orderCode}</code> và mã giao dịch ngân hàng.{' '}
            <strong>Không chuyển thêm.</strong>
          </p>
        </Card>
      )}

      {isReviewRequired && (
        <Card className="border-amber-300 bg-amber-50 p-6 space-y-2">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2 text-amber-900 font-extrabold text-lg">
              <ShieldAlert size={22} /> Giao dịch cần đối chiếu thêm
            </div>
            <Badge tone="amber">Còn giữ máy: {formatRemaining(order.holdUntil, now)}</Badge>
          </div>
          <p className="text-sm text-amber-950">
            Cửa hàng đã ghi nhận khoản chuyển khoản nhưng số tiền chưa khớp đủ tổng đơn. <strong>Vui lòng không chuyển lại toàn bộ đơn</strong> — hãy liên hệ{' '}
            <strong>{STORE_BANK_INFO.supportPhone}</strong> kèm mã đơn <code className="font-code font-bold">{order.orderCode}</code> để được hướng dẫn xử lý trước mốc{' '}
            <strong>{order.holdUntil ? formatDateTimeVN(order.holdUntil) : '—'}</strong>.
          </p>
        </Card>
      )}

      {isWaitingVerification && (
        <Card className="border-amber-200 bg-amber-50/80 p-6 space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2 text-amber-900 font-extrabold text-lg">
              <Clock size={22} /> Đang chờ cửa hàng đối chiếu
            </div>
            <Badge tone="amber">Còn giữ máy: {formatRemaining(order.holdUntil, now)}</Badge>
          </div>
          <p className="text-sm text-amber-950">
            Cửa hàng đang kiểm tra giao dịch trên tài khoản nhận. <strong>Nếu bạn đã chuyển, vui lòng không chuyển lại.</strong>{' '}
            Mã QR đã được ẩn để tránh chuyển trùng.
          </p>
          <div className="text-xs text-amber-900 space-y-1">
            <p>• Mốc giữ máy tối đa đến: <strong>{order.holdUntil ? formatDateTimeVN(order.holdUntil) : '—'}</strong> (báo chuyển không gia hạn giữ máy).</p>
            {order.reportedAt && <p>• Thời điểm bạn báo đã chuyển: <strong>{formatDateTimeVN(order.reportedAt)}</strong>.</p>}
            <p>• Cần hỗ trợ? Liên hệ {STORE_BANK_INFO.supportPhone} kèm mã đơn <code className="font-code font-bold">{order.orderCode}</code>.</p>
          </div>
        </Card>
      )}

      {isWaitingTransfer && (
        <Card className="p-6 space-y-5">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 pb-4">
            <div>
              <span className="text-xs font-bold uppercase tracking-wider text-blue-600">Bước chuyển khoản QR (Minh họa demo)</span>
              <h2 className="text-xl font-extrabold text-slate-900">Quét mã hoặc chuyển khoản đúng nội dung</h2>
            </div>
            <div className="flex flex-wrap gap-2 text-xs">
              <Badge tone="blue">Hạn chuyển: {order.payBy ? formatTimeVN(order.payBy) : '—'} ({formatRemaining(order.payBy, now)})</Badge>
              <Badge tone="amber">Giữ máy đến: {order.holdUntil ? formatTimeVN(order.holdUntil) : '—'} ({formatRemaining(order.holdUntil, now)})</Badge>
            </div>
          </div>

          <div className="grid gap-6 md:grid-cols-12 items-center">
            <div className="flex flex-col items-center gap-2 md:col-span-5">
              <DemoQrGraphic seed={`${order.orderCode}-${order.transferCode}-${order.totalDue}`} />
              <p className="text-center text-[11px] text-slate-500">
                Mã QR minh họa cho đồ án — không quét chuyển tiền thật.
              </p>
            </div>

            <div className="space-y-3 md:col-span-7 text-sm">
              <div className="rounded-xl border border-slate-200 bg-slate-50 p-4 space-y-2.5 text-xs">
                <div className="flex justify-between gap-2">
                  <span className="text-slate-500">Ngân hàng nhận</span>
                  <strong className="text-slate-900">{STORE_BANK_INFO.bankName}</strong>
                </div>
                <div className="flex justify-between gap-2">
                  <span className="text-slate-500">Chủ tài khoản</span>
                  <strong className="text-slate-900">{STORE_BANK_INFO.accountHolder}</strong>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <span className="text-slate-500">Số tài khoản</span>
                  <div className="flex items-center gap-1.5">
                    <code className="font-code font-bold text-slate-900">{STORE_BANK_INFO.accountNumber}</code>
                    <button
                      type="button"
                      onClick={() => copy(STORE_BANK_INFO.accountNumber, 'số tài khoản')}
                      className="rounded p-1 text-blue-600 hover:bg-blue-50 cursor-pointer"
                    >
                      <Copy size={13} />
                    </button>
                  </div>
                </div>
                <div className="flex items-center justify-between gap-2 border-t border-slate-200 pt-2">
                  <span className="text-slate-500">Số tiền chính xác</span>
                  <div className="flex items-center gap-1.5">
                    <MoneyText amount={order.totalDue} className="text-base text-blue-700" />
                    <button
                      type="button"
                      onClick={() => copy(String(order.totalDue), 'số tiền')}
                      className="rounded p-1 text-blue-600 hover:bg-blue-50 cursor-pointer"
                    >
                      <Copy size={13} />
                    </button>
                  </div>
                </div>
                <div className="flex items-center justify-between gap-2 border-t border-slate-200 pt-2">
                  <span className="text-slate-500">Nội dung chuyển khoản</span>
                  <div className="flex items-center gap-1.5">
                    <SkuTag sku={order.transferCode ?? order.orderCode} className="bg-blue-50 border-blue-200 text-blue-800" />
                    <button
                      type="button"
                      onClick={() => copy(order.transferCode ?? order.orderCode, 'nội dung chuyển khoản')}
                      className="rounded p-1 text-blue-600 hover:bg-blue-50 cursor-pointer"
                    >
                      <Copy size={13} />
                    </button>
                  </div>
                </div>
              </div>

              <div className="flex flex-wrap gap-2.5">
                <Button className="flex-1" size="lg" onClick={onReportTransferred}>
                  Tôi đã chuyển khoản
                </Button>
                <Button variant="outline" size="lg" onClick={onCancelUnpaid}>
                  Hủy vì chưa chuyển
                </Button>
              </div>
              <p className="text-[11px] text-slate-500">
                Nút “Tôi đã chuyển khoản” chỉ gửi thông báo đưa đơn lên hàng đợi kiểm tra và ẩn QR — <strong>không xác nhận tiền và không gia hạn giữ máy 30 phút</strong>.
              </p>
            </div>
          </div>
        </Card>
      )}
    </div>
  )
}
