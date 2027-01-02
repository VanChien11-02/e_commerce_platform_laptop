import { Copy, Download, QrCode } from 'lucide-react'
import { useState } from 'react'
import type { BankInfo } from '../types'

interface VietQrCodeCardProps {
  bankInfo: BankInfo
  fallbackSeed: string
  orderCode: string
  onCopyPayload?: (payload: string) => void
  fallbackGraphic: React.ReactNode
}

export function VietQrCodeCard({
  bankInfo,
  orderCode,
  onCopyPayload,
  fallbackGraphic,
}: VietQrCodeCardProps) {
  const [imageError, setImageError] = useState(false)
  const hasRealVietQr = Boolean(bankInfo.vietqrImageUrl && !imageError)

  if (!hasRealVietQr) {
    return (
      <div className="flex flex-col items-center gap-2">
        {fallbackGraphic}
        <p className="max-w-[220px] text-center text-[11px] text-slate-500">
          {imageError
            ? 'Không tải được ảnh từ máy chủ VietQR — vui lòng chuyển khoản thủ công theo thông tin bên cạnh.'
            : 'Chưa cấu hình mã BIN VietQR — đang hiển thị mã QR minh họa.'}
        </p>
        {bankInfo.vietqrPayload && onCopyPayload && (
          <button
            type="button"
            onClick={() => onCopyPayload(bankInfo.vietqrPayload!)}
            className="inline-flex items-center gap-1 rounded-lg border border-blue-200 bg-blue-50 px-2.5 py-1 text-[11px] font-semibold text-blue-700 hover:bg-blue-100 cursor-pointer"
          >
            <Copy size={12} /> Sao chép chuỗi VietQR
          </button>
        )}
      </div>
    )
  }

  return (
    <div className="flex flex-col items-center gap-2.5">
      <div className="overflow-hidden rounded-2xl border border-blue-200 bg-white p-2 shadow-sm">
        <div className="mb-1.5 flex items-center justify-between gap-2 px-1 text-[10px]">
          <span className="inline-flex items-center gap-1 font-extrabold text-blue-700">
            <QrCode size={12} /> VietQR · NAPAS 247
          </span>
          {bankInfo.vietqrBankBin && (
            <span className="font-code rounded bg-slate-100 px-1.5 py-0.5 font-semibold text-slate-600">
              BIN {bankInfo.vietqrBankBin}
            </span>
          )}
        </div>
        <img
          src={bankInfo.vietqrImageUrl!}
          alt={`Mã VietQR thanh toán đơn ${orderCode}`}
          onError={() => setImageError(true)}
          className="h-auto w-56 max-w-full rounded-xl object-contain bg-white"
        />
      </div>

      <div className="flex flex-wrap items-center justify-center gap-2">
        <a
          href={bankInfo.vietqrImageUrl!}
          target="_blank"
          rel="noopener noreferrer"
          download={`vietqr-${orderCode}.png`}
          className="inline-flex items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-700 transition hover:border-blue-400 hover:text-blue-700"
        >
          <Download size={12} /> Mở / Tải mã QR
        </a>
        {bankInfo.vietqrPayload && onCopyPayload && (
          <button
            type="button"
            onClick={() => onCopyPayload(bankInfo.vietqrPayload!)}
            className="inline-flex items-center gap-1 rounded-lg border border-blue-200 bg-blue-50 px-2.5 py-1 text-[11px] font-semibold text-blue-700 transition hover:bg-blue-100 cursor-pointer"
          >
            <Copy size={12} /> Sao chép chuỗi VietQR
          </button>
        )}
      </div>

      <p className="max-w-[240px] text-center text-[11px] text-slate-500">
        Mở ứng dụng ngân hàng bất kỳ hỗ trợ VietQR để quét. Số tiền và nội dung chuyển khoản được điền sẵn.
      </p>
    </div>
  )
}
