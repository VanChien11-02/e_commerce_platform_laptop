import { ExternalLink, MessageCircle } from 'lucide-react'
import { useToast } from '../../../shared/ui'

interface ZaloConsultButtonProps {
  url: string | null
  phone?: string | null
  label?: string
  compact?: boolean
  note?: string | null
}

export function ZaloConsultButton({
  url,
  phone,
  label = 'Liên hệ nhân viên tư vấn qua Zalo',
  compact = false,
  note,
}: ZaloConsultButtonProps) {
  const { toast } = useToast()

  const handleOpen = () => {
    if (!url) {
      toast(
        'Liên kết Zalo hỗ trợ chưa được quản trị viên cấu hình (ZALO_SUPPORT_URL hoặc ZALO_SUPPORT_PHONE).',
        'info',
      )
      return
    }
    toast('Đang mở Zalo trong tab mới để kết nối nhân viên tư vấn. Nội dung chat vẫn được giữ nguyên.', 'info')
  }

  if (!url) {
    return (
      <button
        type="button"
        onClick={handleOpen}
        className={
          compact
            ? 'inline-flex items-center gap-1.5 rounded-lg border border-sky-200 bg-sky-50 px-2.5 py-1.5 text-[11px] font-semibold text-sky-800 transition hover:bg-sky-100 cursor-pointer'
            : 'flex w-full items-center justify-center gap-2 rounded-xl border border-sky-200 bg-sky-50 px-3.5 py-2.5 text-xs font-bold text-sky-800 transition hover:bg-sky-100 cursor-pointer'
        }
      >
        <MessageCircle size={compact ? 13 : 15} />
        <span>{label}</span>
      </button>
    )
  }

  return (
    <div className={compact ? '' : 'space-y-1.5'}>
      {!compact && note && <p className="text-[11px] leading-relaxed text-slate-600">{note}</p>}
      <a
        href={url}
        target="_blank"
        rel="noopener noreferrer"
        onClick={handleOpen}
        className={
          compact
            ? 'inline-flex items-center gap-1.5 rounded-lg bg-[#0068FF] px-2.5 py-1.5 text-[11px] font-semibold text-white shadow-xs transition hover:bg-[#0055d4]'
            : 'flex w-full items-center justify-center gap-2 rounded-xl bg-[#0068FF] px-3.5 py-2.5 text-xs font-bold text-white shadow-xs transition hover:bg-[#0055d4]'
        }
      >
        <MessageCircle size={compact ? 13 : 15} />
        <span>{label}</span>
        {phone && !compact && <span className="font-code opacity-90">({phone})</span>}
        <ExternalLink size={compact ? 11 : 13} className="opacity-85" />
      </a>
    </div>
  )
}
