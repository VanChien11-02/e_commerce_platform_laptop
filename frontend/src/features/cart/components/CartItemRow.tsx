import { Trash2 } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Badge, MoneyText, SkuTag } from '../../../shared/ui'
import type { CartLineView } from '../types'

export function CartItemRow({
  line,
  onUpdateQty,
  onRemove,
}: {
  line: CartLineView
  onUpdateQty: (nextQty: number) => void
  onRemove: () => void
}) {
  const overStock = line.quantity > line.availableQty || line.availableQty <= 0

  return (
    <div className="flex flex-col gap-4 rounded-2xl border border-slate-200 bg-white p-4 sm:flex-row sm:items-center">
      <Link to={`/products/${line.product.slug}?sku=${line.variant.sku}`} className="w-full shrink-0 sm:w-28">
        <img
          src={line.coverImage}
          alt={line.product.name}
          className="aspect-[16/10] w-full rounded-xl border border-slate-100 bg-slate-50 object-cover"
        />
      </Link>

      <div className="min-w-0 flex-1 space-y-1">
        <div className="flex flex-wrap items-center gap-2">
          <Link
            to={`/products/${line.product.slug}?sku=${line.variant.sku}`}
            className="font-bold text-slate-900 hover:text-blue-700"
          >
            {line.product.name}
          </Link>
          <SkuTag sku={line.variant.sku} />
          <Badge tone={overStock ? 'rose' : line.availableQty === 1 ? 'amber' : 'emerald'}>
            {line.availableQty <= 0 ? 'Tạm hết hàng' : `Còn ${line.availableQty} máy`}
          </Badge>
        </div>
        <p className="text-xs text-slate-500">{line.configuration}</p>
        <p className="text-xs text-slate-500">
          Đơn giá hiện tại: <MoneyText amount={line.unitPrice} className="text-slate-900" /> · Bảo hành{' '}
          {line.variant.warrantyMonths} tháng
        </p>
        {overStock && (
          <p className="text-xs font-semibold text-rose-600">
            Số lượng trong giỏ vượt quá tồn khả dụng ({line.availableQty}). Vui lòng giảm số lượng hoặc xóa dòng này.
          </p>
        )}
      </div>

      <div className="flex items-center justify-between gap-4 sm:flex-col sm:items-end">
        <MoneyText amount={line.lineTotal} className="text-base text-blue-700" />

        <div className="flex items-center gap-2">
          <div className="inline-flex items-center rounded-lg border border-slate-300 bg-white">
            <button
              type="button"
              onClick={() => onUpdateQty(line.quantity - 1)}
              className="px-2.5 py-1 text-xs font-bold text-slate-700 hover:bg-slate-50 cursor-pointer"
            >
              −
            </button>
            <span className="font-code w-8 text-center text-xs font-bold">{line.quantity}</span>
            <button
              type="button"
              disabled={line.quantity >= line.availableQty}
              onClick={() => onUpdateQty(line.quantity + 1)}
              className="px-2.5 py-1 text-xs font-bold text-slate-700 hover:bg-slate-50 disabled:opacity-40 cursor-pointer"
            >
              +
            </button>
          </div>
          <button
            type="button"
            onClick={onRemove}
            className="rounded-lg border border-slate-200 p-1.5 text-slate-400 hover:border-rose-300 hover:text-rose-600 cursor-pointer"
            aria-label="Xóa khỏi giỏ"
          >
            <Trash2 size={15} />
          </button>
        </div>
      </div>
    </div>
  )
}
