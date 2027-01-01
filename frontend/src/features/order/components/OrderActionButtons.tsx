import { Button } from '../../../shared/ui'
import type { Order } from '../types'

/**
 * TV3 · Chỉ hiển thị các nút chuyển trạng thái hợp lệ tiếp theo cho quản trị viên.
 */
export function OrderActionButtons({
  order,
  onConfirmCod,
  onCancel,
  onShip,
  onDeliver,
  onReturning,
  onCompleteReturn,
  onPickup,
}: {
  order: Order
  onConfirmCod: () => void
  onCancel: () => void
  onShip: () => void
  onDeliver: () => void
  onReturning: () => void
  onCompleteReturn: () => void
  onPickup?: () => void
}) {
  if (order.status === 'DELIVERED' || order.status === 'RETURNED' || order.status === 'CANCELLED') {
    return <span className="text-xs font-medium text-slate-400">Đơn đã kết thúc</span>
  }

  return (
    <div className="flex flex-wrap gap-2">
      {order.status === 'PENDING' && order.paymentMethod === 'COD' && (
        <Button size="sm" onClick={onConfirmCod}>
          Xác nhận &amp; Giữ hàng
        </Button>
      )}
      {order.status === 'CONFIRMED' && order.delivery?.method==='PICKUP' && <Button size="sm" disabled={!onPickup} onClick={onPickup}>Bàn giao tại cửa hàng</Button>}
      {order.status === 'CONFIRMED' && order.delivery?.method!=='PICKUP' && (
        <Button size="sm" onClick={onShip}>
          Bàn giao vận chuyển
        </Button>
      )}
      {(order.status === 'PENDING' || order.status === 'CONFIRMED') && (
        <Button size="sm" variant="danger" onClick={onCancel}>
          Hủy đơn
        </Button>
      )}
      {order.status === 'SHIPPING' && (
        <>
          <Button size="sm" onClick={onDeliver}>
            Giao thành công
          </Button>
          <Button size="sm" variant="outline" onClick={onReturning}>
            Giao thất bại → Chờ hàng về
          </Button>
        </>
      )}
      {order.status === 'RETURNING' && (
        <Button size="sm" variant="secondary" onClick={onCompleteReturn}>
          Ghi nhận nhận lại hàng
        </Button>
      )}
    </div>
  )
}
