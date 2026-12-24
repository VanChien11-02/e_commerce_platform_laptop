import { ArrowRight, Info } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Button, Card, MoneyText } from '../../../shared/ui'

export function CartSummary({
  itemCount,
  subtotal,
  hasStockIssue,
}: {
  itemCount: number
  subtotal: number
  hasStockIssue: boolean
}) {
  return (
    <Card className="p-5 space-y-4 self-start">
      <h2 className="text-base font-bold text-slate-900">Tóm tắt giỏ hàng</h2>
      <div className="space-y-2 text-sm">
        <div className="flex justify-between text-slate-600">
          <span>Tổng số lượng máy</span>
          <span className="font-code font-bold text-slate-900">{itemCount}</span>
        </div>
        <div className="flex justify-between text-slate-600">
          <span>Tạm tính (trước mã ưu đãi)</span>
          <MoneyText amount={subtotal} className="text-slate-900" />
        </div>
        <div className="flex justify-between text-slate-600">
          <span>Phí giao hàng tiêu chuẩn</span>
          <span className="font-semibold text-emerald-700">Miễn phí</span>
        </div>
      </div>

      <div className="rounded-xl border border-blue-200 bg-blue-50/70 p-3 text-xs text-blue-950 flex gap-2">
        <Info size={15} className="mt-0.5 shrink-0 text-blue-600" />
        <span>
          <strong>Giỏ hàng chưa giữ máy.</strong> Mã ưu đãi (như <code className="font-code font-bold">LAP300</code>) và
          tồn kho thực tế được kiểm tra lại tại bước Đặt hàng.
        </span>
      </div>

      <Link to={hasStockIssue ? '#' : '/checkout'} className={hasStockIssue ? 'pointer-events-none block' : 'block'}>
        <Button className="w-full" size="lg" disabled={hasStockIssue}>
          Tiến hành đặt hàng <ArrowRight size={16} />
        </Button>
      </Link>
    </Card>
  )
}
