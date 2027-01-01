import { ArrowRight, Info } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Button, Card, MoneyText } from '../../../shared/ui'

export function CartSummary({
  itemCount,
  subtotal,
  hasStockIssue,
  checkoutEnabled = true,
  allowItemSelection = false,
  shippingQuoted = false,
}: {
  itemCount: number
  subtotal: number | null
  hasStockIssue: boolean
  checkoutEnabled?: boolean
  allowItemSelection?: boolean
  shippingQuoted?: boolean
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
          {subtotal === null ? <span className="font-semibold text-amber-800">Cần kiểm tra lại giá</span>
            : <MoneyText amount={subtotal} className="text-slate-900" />}
        </div>
        <div className="flex justify-between text-slate-600">
          <span>Phí giao hàng tiêu chuẩn</span>
          <span className="font-semibold text-slate-700">{shippingQuoted?'Tính ở bước đặt hàng':'Miễn phí'}</span>
        </div>
      </div>

      <div className="rounded-xl border border-blue-200 bg-blue-50/70 p-3 text-xs text-blue-950 flex gap-2">
        <Info size={15} className="mt-0.5 shrink-0 text-blue-600" />
        <span>
          <strong>Giỏ hàng chưa giữ máy.</strong> Giá, ưu đãi và tồn kho được kiểm tra lại tại bước đặt hàng.
        </span>
      </div>

      {subtotal === null && <p className="text-xs text-amber-800">Giá trị giỏ đã thay đổi vượt giới hạn hỗ trợ. Bạn có thể giảm số lượng hoặc xóa sản phẩm.</p>}
      {checkoutEnabled && ((!hasStockIssue && subtotal !== null) || allowItemSelection) ? <Link to="/checkout" className="block">
        <Button className="w-full" size="lg">
          Tiến hành đặt hàng <ArrowRight size={16} />
        </Button>
      </Link> : <Button className="w-full" size="lg" disabled>Tiến hành đặt hàng <ArrowRight size={16} /></Button>}
      {!checkoutEnabled && <p className="text-xs text-slate-600">Chưa thể đặt hàng lúc này. Bạn vẫn có thể lưu và chỉnh sửa giỏ.</p>}
      {checkoutEnabled && allowItemSelection && <p className="text-xs text-slate-600">Bạn có thể chọn riêng các sản phẩm cần mua ở bước tiếp theo.</p>}
    </Card>
  )
}
