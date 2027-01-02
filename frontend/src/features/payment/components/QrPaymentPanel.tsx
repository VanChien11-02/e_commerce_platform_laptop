import { CheckCircle2, Clock, Copy, ShieldAlert } from 'lucide-react'
import { Badge, Button, Card, MoneyText, RefundStatusPill, SkuTag, useToast } from '../../../shared/ui'
import { formatDateTimeVN, formatTimeVN } from '../../../shared/utils/format'
import { resolveQrPanelState } from '../paymentViewModel'
import type { OrderPaymentDetail } from '../types'
import { VietQrCodeCard } from './VietQrCodeCard'

function formatRemaining(targetIso: string | null, now: Date): string {
  if (!targetIso) return '00:00'
  const diffSec = Math.max(0, Math.floor((new Date(targetIso).getTime() - now.getTime()) / 1000))
  const mm = String(Math.floor(diffSec / 60)).padStart(2, '0')
  const ss = String(diffSec % 60).padStart(2, '0')
  return `${mm}:${ss}`
}

export function DemoQrGraphic({ seed }: { seed: string }) {
  const cells: Array<{ x: number; y: number }> = []
  let hash = 7
  for (let i = 0; i < seed.length; i++) hash = (hash * 31 + seed.charCodeAt(i)) % 9973
  for (let y = 0; y < 15; y++) {
    for (let x = 0; x < 15; x++) {
      const inFinder = (x < 5 && y < 5) || (x >= 10 && y < 5) || (x < 5 && y >= 10)
      if (inFinder) continue
      if ((x * 17 + y * 29 + hash) % 7 < 3) {
        cells.push({ x, y })
      }
    }
  }
  return (
    <svg
      viewBox="0 0 170 170"
      className="h-44 w-44 rounded-xl border border-slate-200 bg-white p-2.5 shadow-xs"
      aria-label="Mã QR chuyển khoản minh họa"
    >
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
  detail,
  effectiveNow,
  onReportTransferred,
  onCancelUnpaid,
  reporting = false,
  cancelling = false,
}: {
  detail: OrderPaymentDetail
  effectiveNow: Date
  onReportTransferred: () => void
  onCancelUnpaid: () => void
  reporting?: boolean
  cancelling?: boolean
}) {
  const { toast } = useToast()
  const state = resolveQrPanelState(detail, effectiveNow)
  const { bankInfo, money } = detail
  const busy = reporting || cancelling

  const copy = (text: string, label: string) => {
    void navigator.clipboard?.writeText(text)
    toast(`Đã sao chép ${label}: ${text}`, 'success')
  }

  return (
    <div className="space-y-5">
      {state.phase === 'CONFIRMED_PAID' && (
        <Card className="border-emerald-200 bg-emerald-50/70 p-6 space-y-2">
          <div className="flex items-center gap-2 text-emerald-800 font-extrabold text-lg">
            <CheckCircle2 size={22} /> Đã xác nhận thanh toán QR
          </div>
          <p className="text-sm text-emerald-950">
            Đã nhận <MoneyText amount={money.received || detail.totalDue} className="text-emerald-800" />.{' '}
            {detail.status === 'CONFIRMED'
              ? 'Đơn đang được chuẩn bị.'
              : 'Thanh toán đã hoàn tất theo trạng thái đơn hiện tại.'}{' '}
            Khi nhận máy bạn <strong>không cần trả thêm</strong> (thu hộ COD:{' '}
            <MoneyText amount={money.collectOnDelivery} className="text-emerald-800" />).
          </p>
          {money.refundPending > 0 && (
            <p className="text-xs font-semibold text-amber-800">
              Cửa hàng ghi nhận khoản chuyển thừa <MoneyText amount={money.refundPending} /> đang chờ hoàn thủ công.
            </p>
          )}
          {money.refunded > 0 && (
            <p className="text-xs font-semibold text-emerald-800">
              Đã hoàn trả <MoneyText amount={money.refunded} /> cho đơn hàng này.
            </p>
          )}
        </Card>
      )}

      {state.phase === 'EXPIRED' && (
        <Card className="border-rose-200 bg-rose-50/80 p-6 space-y-2">
          <div className="flex items-center gap-2 text-rose-800 font-extrabold text-lg">
            <ShieldAlert size={22} /> Đã hết hạn giữ hàng
          </div>
          <p className="text-sm text-rose-950">
            Cửa hàng không còn giữ máy cho đơn này. Nếu bạn đã chuyển tiền, vui lòng liên hệ{' '}
            <strong>{bankInfo.supportPhone}</strong> kèm mã đơn{' '}
            <code className="font-code font-bold">{detail.orderCode}</code> và mã giao dịch ngân hàng.{' '}
            <strong>Không chuyển thêm.</strong>
          </p>
          {money.refundPending > 0 && (
            <p className="text-xs font-semibold text-amber-900">
              Khoản tiền đã ghi nhận <MoneyText amount={money.refundPending} /> đang ở trạng thái chờ hoàn thủ công.
            </p>
          )}
          {money.refunded > 0 && (
            <p className="text-xs font-semibold text-emerald-800">
              Cửa hàng đã hoàn trả <MoneyText amount={money.refunded} /> cho đơn hàng này.
            </p>
          )}
        </Card>
      )}

      {state.phase === 'REVIEW_REQUIRED' && (
        <Card className="border-amber-300 bg-amber-50 p-6 space-y-2">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2 text-amber-900 font-extrabold text-lg">
              <ShieldAlert size={22} /> Giao dịch cần đối chiếu thêm
            </div>
            <Badge tone="amber">Còn giữ máy: {formatRemaining(detail.holdUntil, effectiveNow)}</Badge>
          </div>
          <p className="text-sm text-amber-950">
            Cửa hàng đã ghi nhận <MoneyText amount={money.received} className="text-amber-900" /> nhưng chưa khớp đủ
            tổng đơn <MoneyText amount={detail.totalDue} className="text-amber-900" />.{' '}
            <strong>Vui lòng không chuyển lại toàn bộ đơn</strong> — hãy liên hệ{' '}
            <strong>{bankInfo.supportPhone}</strong> kèm mã đơn{' '}
            <code className="font-code font-bold">{detail.orderCode}</code> để được hướng dẫn xử lý trước mốc{' '}
            <strong>{detail.holdUntil ? formatDateTimeVN(detail.holdUntil) : '—'}</strong>.
          </p>
        </Card>
      )}

      {state.phase === 'WAITING_VERIFICATION' && (
        <Card className="border-amber-200 bg-amber-50/80 p-6 space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2 text-amber-900 font-extrabold text-lg">
              <Clock size={22} /> Đang chờ cửa hàng đối chiếu
            </div>
            <Badge tone="amber">Còn giữ máy: {formatRemaining(detail.holdUntil, effectiveNow)}</Badge>
          </div>
          <p className="text-sm text-amber-950">
            Cửa hàng đang kiểm tra giao dịch trên tài khoản nhận.{' '}
            <strong>Nếu bạn đã chuyển, vui lòng không chuyển lại.</strong> Mã QR đã được ẩn để tránh chuyển trùng.
          </p>
          <div className="text-xs text-amber-900 space-y-1">
            <p>
              • Mốc giữ máy tối đa đến:{' '}
              <strong>{detail.holdUntil ? formatDateTimeVN(detail.holdUntil) : '—'}</strong> (báo chuyển không gia hạn
              giữ máy).
            </p>
            {detail.reportedAt && (
              <p>
                • Thời điểm bạn báo đã chuyển: <strong>{formatDateTimeVN(detail.reportedAt)}</strong>.
              </p>
            )}
            <p>
              • Cần hỗ trợ? Liên hệ {bankInfo.supportPhone} kèm mã đơn{' '}
              <code className="font-code font-bold">{detail.orderCode}</code>.
            </p>
          </div>
        </Card>
      )}

      {state.phase === 'WAITING_TRANSFER' && state.qrVisible && (
        <Card className="p-6 space-y-5">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 pb-4">
            <div>
              <span className="text-xs font-bold uppercase tracking-wider text-blue-600">
                {bankInfo.vietqrImageUrl ? 'Thanh toán VietQR · NAPAS 247' : 'Bước chuyển khoản QR (Minh họa demo)'}
              </span>
              <h2 className="text-xl font-extrabold text-slate-900">Quét mã hoặc chuyển khoản đúng nội dung</h2>
            </div>
            <div className="flex flex-wrap gap-2 text-xs">
              <Badge tone="blue">
                Hạn chuyển: {detail.payBy ? formatTimeVN(detail.payBy) : '—'} (
                {formatRemaining(detail.payBy, effectiveNow)})
              </Badge>
              <Badge tone="amber">
                Giữ máy đến: {detail.holdUntil ? formatTimeVN(detail.holdUntil) : '—'} (
                {formatRemaining(detail.holdUntil, effectiveNow)})
              </Badge>
            </div>
          </div>

          <div className="grid gap-6 md:grid-cols-12 items-center">
            <div className="flex flex-col items-center gap-2 md:col-span-5">
              <VietQrCodeCard
                bankInfo={bankInfo}
                fallbackSeed={`${detail.orderCode}-${detail.transferCode}-${detail.totalDue}`}
                orderCode={detail.orderCode}
                onCopyPayload={payload => copy(payload, 'chuỗi VietQR (EMVCo)')}
                fallbackGraphic={<DemoQrGraphic seed={`${detail.orderCode}-${detail.transferCode}-${detail.totalDue}`} />}
              />
            </div>

            <div className="space-y-3 md:col-span-7 text-sm">
              <div className="rounded-xl border border-slate-200 bg-slate-50 p-4 space-y-2.5 text-xs">
                <div className="flex justify-between gap-2">
                  <span className="text-slate-500">Ngân hàng nhận</span>
                  <strong className="text-slate-900">{bankInfo.bankName}</strong>
                </div>
                <div className="flex justify-between gap-2">
                  <span className="text-slate-500">Chủ tài khoản</span>
                  <strong className="text-slate-900">{bankInfo.accountHolder}</strong>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <span className="text-slate-500">Số tài khoản</span>
                  <div className="flex items-center gap-1.5">
                    <code className="font-code font-bold text-slate-900">{bankInfo.accountNumber}</code>
                    <button
                      type="button"
                      onClick={() => copy(bankInfo.accountNumber, 'số tài khoản')}
                      className="rounded p-1 text-blue-600 hover:bg-blue-50 cursor-pointer"
                    >
                      <Copy size={13} />
                    </button>
                  </div>
                </div>
                <div className="flex items-center justify-between gap-2 border-t border-slate-200 pt-2">
                  <span className="text-slate-500">Số tiền chính xác</span>
                  <div className="flex items-center gap-1.5">
                    <MoneyText amount={detail.totalDue} className="text-base text-blue-700" />
                    <button
                      type="button"
                      onClick={() => copy(String(detail.totalDue), 'số tiền')}
                      className="rounded p-1 text-blue-600 hover:bg-blue-50 cursor-pointer"
                    >
                      <Copy size={13} />
                    </button>
                  </div>
                </div>
                <div className="flex items-center justify-between gap-2 border-t border-slate-200 pt-2">
                  <span className="text-slate-500">Nội dung chuyển khoản</span>
                  <div className="flex items-center gap-1.5">
                    <SkuTag
                      sku={detail.transferCode ?? detail.orderCode}
                      className="bg-blue-50 border-blue-200 text-blue-800"
                    />
                    <button
                      type="button"
                      onClick={() => copy(detail.transferCode ?? detail.orderCode, 'nội dung chuyển khoản')}
                      className="rounded p-1 text-blue-600 hover:bg-blue-50 cursor-pointer"
                    >
                      <Copy size={13} />
                    </button>
                  </div>
                </div>
              </div>

              <div className="flex flex-wrap gap-2.5">
                {state.canReport && (
                  <Button className="flex-1" size="lg" disabled={busy} onClick={onReportTransferred}>
                    {reporting ? 'Đang gửi thông báo…' : 'Tôi đã chuyển khoản'}
                  </Button>
                )}
                {state.canCancelUnpaid && (
                  <Button variant="outline" size="lg" disabled={busy} onClick={onCancelUnpaid}>
                    {cancelling ? 'Đang hủy đơn…' : 'Hủy vì chưa chuyển'}
                  </Button>
                )}
              </div>
              <p className="text-[11px] text-slate-500">
                Nút “Tôi đã chuyển khoản” chỉ gửi thông báo đưa đơn lên hàng đợi kiểm tra và ẩn QR —{' '}
                <strong>không xác nhận tiền và không gia hạn giữ máy 30 phút</strong>.
              </p>
            </div>
          </div>
        </Card>
      )}

      {detail.matchedTransactions.length > 0 && (
        <Card className="p-5 space-y-3 text-xs">
          <h3 className="text-sm font-bold text-slate-900">Giao dịch ngân hàng đã đối chiếu</h3>
          <div className="space-y-2">
            {detail.matchedTransactions.map(tx => (
              <div
                key={tx.id}
                className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 bg-slate-50/70 p-3"
              >
                <div className="space-y-0.5">
                  <div className="flex items-center gap-2">
                    <code className="font-code font-bold text-slate-900">{tx.bankReference}</code>
                    <RefundStatusPill status={tx.refundStatus} />
                  </div>
                  <p className="text-[11px] text-slate-500">
                    Ghi có: {formatDateTimeVN(tx.creditedAt)}
                    {tx.content ? ` · Nội dung: ${tx.content}` : ''}
                  </p>
                  {tx.refundAmount > 0 && (
                    <p className="text-[11px] text-amber-800">
                      Hoàn tiền: <MoneyText amount={tx.refundAmount} />
                      {tx.refundReference ? ` · Mã hoàn: ${tx.refundReference}` : ''}
                    </p>
                  )}
                  {tx.note && <p className="text-[11px] text-slate-600">{tx.note}</p>}
                </div>
                <MoneyText amount={tx.amount} className="text-sm text-slate-900" />
              </div>
            ))}
          </div>
        </Card>
      )}
    </div>
  )
}
