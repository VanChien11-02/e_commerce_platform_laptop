import { AlertTriangle } from 'lucide-react'
import { Button } from '../../../shared/ui'

export function PriceChangeAlert({
  message,
  onAcceptNewPrice,
}: {
  message: string
  onAcceptNewPrice: () => void
}) {
  return (
    <div className="rounded-2xl border border-amber-300 bg-amber-50 p-4 text-sm text-amber-950 space-y-3">
      <div className="flex items-start gap-2.5">
        <AlertTriangle size={18} className="mt-0.5 shrink-0 text-amber-600" />
        <div>
          <p className="font-bold">Giá bán sản phẩm vừa thay đổi</p>
          <p className="mt-0.5 text-xs leading-relaxed">{message}</p>
        </div>
      </div>
      <Button size="sm" variant="secondary" onClick={onAcceptNewPrice}>
        Tôi đã xem giá mới và đồng ý cập nhật tổng tiền
      </Button>
    </div>
  )
}
