import { Clock, QrCode, Truck } from 'lucide-react'
import { isQrWindowOpen } from '../../../shared/utils/vnClock'
import type { PaymentMethod } from '../types'

/**
 * TV2 + TV4 · Chọn phương thức COD / QR.
 * Ngoài khung 08:00–20:30 giờ VN: khóa chọn QR kèm thông báo rõ, KHÔNG tự đổi sang COD.
 */
export function PaymentMethodSelector({
  value,
  onChange,
}: {
  value: PaymentMethod | null
  onChange: (method: PaymentMethod) => void
}) {
  const qrOpen = isQrWindowOpen()

  return (
    <div className="space-y-3">
      <h2 className="text-base font-bold text-slate-900">Phương thức thanh toán</h2>
      <div className="grid gap-3 sm:grid-cols-2">
        <button
          type="button"
          onClick={() => onChange('COD')}
          className={`rounded-2xl border p-4 text-left transition cursor-pointer ${
            value === 'COD'
              ? 'border-blue-600 bg-blue-50/70 ring-1 ring-blue-600'
              : 'border-slate-200 bg-white hover:border-blue-400'
          }`}
        >
          <div className="flex items-center gap-2 font-bold text-slate-900">
            <Truck size={18} className="text-blue-600" />
            <span>Thanh toán khi nhận hàng (COD)</span>
          </div>
          <p className="mt-1.5 text-xs leading-relaxed text-slate-600">
            Nhận đơn cả ngày. <strong>Đơn chờ xác nhận chưa giữ máy</strong> — cửa hàng giữ máy khi xác nhận đủ tồn kho. Thu tiền khi giao thành công.
          </p>
        </button>

        <button
          type="button"
          disabled={!qrOpen}
          onClick={() => qrOpen && onChange('QR')}
          className={`rounded-2xl border p-4 text-left transition ${
            !qrOpen
              ? 'cursor-not-allowed border-slate-200 bg-slate-100 opacity-75'
              : value === 'QR'
                ? 'cursor-pointer border-blue-600 bg-blue-50/70 ring-1 ring-blue-600'
                : 'cursor-pointer border-slate-200 bg-white hover:border-blue-400'
          }`}
        >
          <div className="flex items-center justify-between gap-2">
            <span className="flex items-center gap-2 font-bold text-slate-900">
              <QrCode size={18} className={qrOpen ? 'text-blue-600' : 'text-slate-400'} />
              <span>Chuyển khoản QR trước</span>
            </span>
            <span className={`text-[11px] font-bold ${qrOpen ? 'text-emerald-700' : 'text-amber-700'}`}>
              {qrOpen ? '08:00–20:30' : 'Đang đóng'}
            </span>
          </div>
          <p className="mt-1.5 text-xs leading-relaxed text-slate-600">
            {qrOpen
              ? 'Khóa đủ tồn kho trước khi hiện mã QR. Bạn có 15 phút chuyển khoản, cửa hàng giữ máy tối đa 30 phút để đối chiếu thủ công.'
              : 'Cửa hàng nhận đơn chuyển khoản từ 08:00 đến trước 20:30. Bạn có thể chọn COD hoặc quay lại sau.'}
          </p>
        </button>
      </div>

      {!qrOpen && (
        <div className="flex items-start gap-2 rounded-xl border border-amber-200 bg-amber-50 p-3 text-xs text-amber-900">
          <Clock size={15} className="mt-0.5 shrink-0 text-amber-600" />
          <span>
            Ngoài khung nhận QR (08:00–20:30 giờ Việt Nam). Hệ thống không tự chuyển sang COD — vui lòng chủ động chọn{' '}
            <strong>COD</strong> nếu bạn muốn đặt ngay.
          </span>
        </div>
      )}
    </div>
  )
}
