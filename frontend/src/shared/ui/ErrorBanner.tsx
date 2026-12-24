import { AlertCircle } from 'lucide-react'

export function ErrorBanner({ message, onDismiss }: { message: string; onDismiss?: () => void }) {
  if (!message) return null
  return (
    <div className="flex items-start gap-2.5 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800">
      <AlertCircle size={18} className="mt-0.5 shrink-0 text-rose-600" />
      <div className="flex-1">{message}</div>
      {onDismiss && (
        <button type="button" onClick={onDismiss} className="text-xs font-semibold underline cursor-pointer">
          Đóng
        </button>
      )}
    </div>
  )
}
