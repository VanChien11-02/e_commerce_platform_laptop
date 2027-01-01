import { MoneyText } from '../../../shared/ui'
import type { OrderMoneySummary } from '../types'

/**
 * Hiển thị các khoản tiền thực nhận và hoàn tiền từ view `order_money`.
 * Tách nhãn "Tổng tiền đã nhận" để tránh nhầm với trạng thái PAID khi đơn chuyển thiếu hoặc đã hủy/hoàn.
 */
export function OrderMoneyBreakdown({
  money,
  variant = 'summary',
}: {
  money?: OrderMoneySummary
  variant?: 'summary' | 'inline'
}) {
  if (!money) return null
  if (money.received <= 0 && money.refundPending <= 0 && money.refunded <= 0) {
    return null
  }

  if (variant === 'inline') {
    return (
      <>
        {money.received > 0 && (
          <p>
            <strong>Tổng tiền đã nhận:</strong>{' '}
            <MoneyText amount={money.received} className="text-emerald-700" />
          </p>
        )}
        {money.refundPending > 0 && (
          <p className="text-amber-800">
            <strong>Chờ hoàn tiền:</strong>{' '}
            <MoneyText amount={money.refundPending} className="text-amber-800" />
          </p>
        )}
        {money.refunded > 0 && (
          <p className="text-emerald-700">
            <strong>Đã hoàn tiền:</strong>{' '}
            <MoneyText amount={money.refunded} className="text-emerald-700" />
          </p>
        )}
      </>
    )
  }

  return (
    <>
      {money.received > 0 && (
        <div className="flex justify-between text-xs text-slate-600">
          <span>Tổng tiền đã nhận</span>
          <MoneyText amount={money.received} className="text-emerald-700" />
        </div>
      )}
      {money.refundPending > 0 && (
        <div className="flex justify-between text-xs font-semibold text-amber-800">
          <span>Khoản chờ hoàn tiền</span>
          <MoneyText amount={money.refundPending} className="text-amber-800" />
        </div>
      )}
      {money.refunded > 0 && (
        <div className="flex justify-between text-xs text-emerald-700">
          <span>Đã hoàn tiền</span>
          <MoneyText amount={money.refunded} className="text-emerald-700" />
        </div>
      )}
    </>
  )
}
