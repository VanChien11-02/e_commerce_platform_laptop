import {MoneyText,SkuTag} from '../../../shared/ui'
import type {CartLineView} from '../../cart/types'
import {isCheckoutEligible} from '../checkoutModel'
import type {CheckoutQuote} from '../types'
export function CheckoutItems({lines,selectedIds,busy,quote,onToggle}:{lines:CartLineView[];selectedIds:number[];busy:boolean;quote?:CheckoutQuote;onToggle:(id:number)=>void}) {
  return <>{lines.map(line=>{
    const shown=(selectedIds.includes(line.id)?quote?.items.find(item=>item.cartItemId===line.id):undefined)??line
    return <label key={line.id} className="flex cursor-pointer items-start gap-3 rounded-xl border border-slate-200 p-3">
      <input type="checkbox" className="mt-1 h-4 w-4 shrink-0 accent-blue-600" aria-label={`Mua ${shown.sku}`} checked={selectedIds.includes(line.id)} disabled={!isCheckoutEligible(line)||busy} onChange={()=>onToggle(line.id)} />
      <span className="min-w-0 flex-1 space-y-1 text-sm"><span className="block font-bold text-slate-900">{shown.productName}</span>
        <SkuTag sku={shown.sku}/><span className="block break-words text-xs text-slate-500">{shown.configuration}</span>
        <span className="block text-xs text-slate-600">Số lượng: {shown.quantity} · Bảo hành {shown.warrantyMonths} tháng</span>
        {shown.lineTotal!==null&&<MoneyText amount={shown.lineTotal} className="block text-blue-700"/>}
        {!isCheckoutEligible(line)&&<span className="block text-xs font-semibold text-amber-800">Cần chỉnh giỏ: sản phẩm ngừng bán, thiếu tồn hoặc giá vượt giới hạn.</span>}
      </span>
    </label>
  })}</>
}
