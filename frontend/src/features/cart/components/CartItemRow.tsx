import { Trash2 } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Badge, Button, MoneyText, SkuTag } from '../../../shared/ui'
import type { CartLineView } from '../types'

export function CartItemRow({ line, onUpdateQty, onRemove, busy = false, linkToProduct = false }: {
  line: CartLineView; onUpdateQty: (quantity: number) => void; onRemove: () => void
  busy?: boolean; linkToProduct?: boolean
}) {
  const overStock = line.quantity > line.availableQty || line.availableQty <= 0
  const safeQuantity = line.unitPrice === null ? 0 : Math.min(line.availableQty, 2147483647, Math.floor(Number.MAX_SAFE_INTEGER / line.unitPrice))
  const label = <span className="font-bold text-slate-900">{line.productName}</span>
  const photo = <img src={line.coverImage} alt={line.productName}
    className="aspect-[16/10] w-full rounded-xl border border-slate-100 bg-slate-50 object-cover" />
  const href = '/products/' + line.slug + '?sku=' + encodeURIComponent(line.sku)
  return <div className="flex flex-col gap-4 rounded-2xl border border-slate-200 bg-white p-4 sm:flex-row sm:items-center">
    <div className="w-full shrink-0 sm:w-28">{linkToProduct ? <Link to={href}>{photo}</Link> : photo}</div>
    <div className="min-w-0 flex-1 space-y-1">
      <div className="flex flex-wrap items-center gap-2">
        {linkToProduct ? <Link to={href}>{label}</Link> : label}
        <SkuTag sku={line.sku} />
        <Badge tone={!line.active || overStock ? 'rose' : line.availableQty === 1 ? 'amber' : 'emerald'}>
          {!line.active ? 'Ngừng bán' : line.availableQty <= 0 ? 'Tạm hết hàng' : 'Còn ' + line.availableQty + ' máy'}
        </Badge>
      </div>
      <p className="text-xs text-slate-500">{line.configuration}</p>
      <p className="text-xs text-slate-500">Đơn giá hiện tại: {line.unitPrice === null ? 'Cần kiểm tra lại giá' : <MoneyText amount={line.unitPrice} />} · Bảo hành {line.warrantyMonths} tháng</p>
      {overStock && <p className="text-xs font-semibold text-rose-600">Tồn đã thay đổi. Vui lòng giảm số lượng hoặc xóa dòng này.</p>}
      {line.lineTotal === null && <p className="text-xs text-amber-800">Giá trị vượt giới hạn hỗ trợ. Vui lòng giảm số lượng hoặc xóa sản phẩm.</p>}
      {line.active && line.quantity > safeQuantity && safeQuantity > 0 && <Button size="sm" variant="outline" disabled={busy}
        onClick={() => onUpdateQty(safeQuantity)}>Giảm còn {safeQuantity} máy</Button>}
    </div>
    <div className="flex items-center justify-between gap-4 sm:flex-col sm:items-end">
      {line.lineTotal === null ? <span className="text-sm text-amber-800">Cần kiểm tra lại giá</span>
        : <MoneyText amount={line.lineTotal} className="text-base text-blue-700" />}
      <div className="flex items-center gap-2">
        <div className="inline-flex items-center overflow-hidden rounded-lg border border-slate-300 bg-white">
          <button type="button" aria-label={'Giảm số lượng ' + line.sku}
            disabled={busy || line.quantity <= 1 || !line.active || line.quantity - 1 > line.availableQty}
            onClick={() => onUpdateQty(line.quantity - 1)} className="cursor-pointer px-2.5 py-1 text-sm font-bold text-slate-700 transition hover:bg-slate-100 disabled:cursor-not-allowed disabled:opacity-40">−</button>
          <span className="font-code w-8 text-center text-xs font-bold">{line.quantity}</span>
          <button type="button" aria-label={'Tăng số lượng ' + line.sku}
            disabled={busy || !line.active || line.quantity >= safeQuantity || line.lineTotal === null}
            onClick={() => onUpdateQty(line.quantity + 1)} className="cursor-pointer px-2.5 py-1 text-sm font-bold text-slate-700 transition hover:bg-slate-100 disabled:cursor-not-allowed disabled:opacity-40">+</button>
        </div>
        <button type="button" onClick={onRemove} disabled={busy} aria-label={'Xóa ' + line.sku + ' khỏi giỏ'}
          className="cursor-pointer rounded-lg border border-slate-200 p-1.5 text-slate-500 transition hover:border-rose-200 hover:bg-rose-50 hover:text-rose-600 disabled:cursor-not-allowed disabled:opacity-40"><Trash2 size={16} /></button>
      </div>
    </div>
  </div>
}
