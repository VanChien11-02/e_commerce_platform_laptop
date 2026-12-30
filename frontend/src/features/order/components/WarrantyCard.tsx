import { ShieldCheck, ShieldOff } from 'lucide-react'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { STORE_BANK_INFO } from '../../../shared/mock/seedData'
import { Badge, Card, SkuTag } from '../../../shared/ui'
import { formatCalendarDateVN, resolveItemWarranty } from '../orderViewModel'
import type { Order } from '../types'

/**
 * TV3 · Tra cứu thời hạn bảo hành (chỉ có hiệu lực khi đơn DELIVERED, tính từ ngày giao + số tháng chốt lúc đặt).
 */
export function WarrantyCard({ order }: { order: Order }) {
  if (order.status !== 'DELIVERED' || !order.deliveredAt) {
    return (
      <Card className="p-5 text-xs text-slate-600 space-y-1">
        <p className="font-bold text-slate-900">Thông tin bảo hành</p>
        <p>
          Bảo hành chỉ bắt đầu tính từ <strong>ngày giao hàng thành công</strong>. Đơn đang chờ, đang giao hoặc đã hủy
          chưa phát sinh ngày bắt đầu bảo hành.
        </p>
      </Card>
    )
  }

  const useMockClock = isModuleMockEnabled('order')
  const startsOnDisplay = formatCalendarDateVN(
    (!useMockClock && order.items[0]?.warrantyStartsOn) || order.deliveredAt,
  )

  return (
    <Card className="p-5 space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-base font-bold text-slate-900">Tra cứu thời hạn bảo hành</h2>
        <span className="text-xs text-slate-500">Ngày nhận hàng: <strong>{startsOnDisplay}</strong></span>
      </div>

      <div className="space-y-2.5">
        {order.items.map(item => {
          const warranty = resolveItemWarranty(order, item, { useMockClock })
          if (!warranty) return null
          return (
            <div
              key={item.id}
              className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 bg-slate-50 p-3 text-xs"
            >
              <div className="space-y-0.5">
                <div className="flex items-center gap-2">
                  <span className="font-bold text-slate-900">{item.productName}</span>
                  <SkuTag sku={item.sku} />
                </div>
                <p className="text-slate-500">
                  Thời hạn chốt lúc đặt: <strong>{item.warrantyMonths} tháng</strong> · Hết hạn hết ngày{' '}
                  <strong>{warranty.expiresOnLabel}</strong>
                </p>
              </div>
              <Badge tone={warranty.active ? 'emerald' : 'rose'}>
                {warranty.active ? <ShieldCheck size={13} /> : <ShieldOff size={13} />}
                {warranty.active ? 'Đang bảo hành' : 'Đã hết hạn'}
              </Badge>
            </div>
          )
        })}
      </div>

      <div className="rounded-xl border border-blue-200 bg-blue-50/70 p-3 text-xs text-blue-950">
        Khi cần hỗ trợ bảo hành, vui lòng liên hệ <strong>{STORE_BANK_INFO.supportPhone}</strong> hoặc mang máy tới{' '}
        <strong>{STORE_BANK_INFO.storeAddress}</strong> kèm mã đơn <code className="font-code font-bold">{order.orderCode}</code> và mã SKU.
      </div>
    </Card>
  )
}
