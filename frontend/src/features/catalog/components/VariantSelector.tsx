import { MoneyText, SkuTag } from '../../../shared/ui'
import { formatSsd } from '../../../shared/utils/format'
import type { ProductVariant, SkuInventory } from '../types'

export interface VariantOption extends ProductVariant {
  price: number
  cpuModel: string
  gpuModel: string
  gpuType: 'INTEGRATED' | 'DEDICATED'
  inventory: SkuInventory
}

/**
 * TV5 · Bộ chọn cấu hình nguyên bộ (mỗi nút là một SKU đầy đủ — không tách dropdown RAM/SSD rời).
 */
export function VariantSelector({
  variants,
  selectedSku,
  onSelect,
}: {
  variants: VariantOption[]
  selectedSku: string
  onSelect: (sku: string) => void
}) {
  const visibleVariants = variants.filter(v => v.active || v.sku === selectedSku)

  return (
    <div className="space-y-2.5">
      <div className="flex flex-wrap items-center justify-between gap-1 text-xs">
        <span className="font-bold text-slate-900">Chọn cấu hình có sẵn (nguyên bộ theo SKU):</span>
        <span className="text-slate-500">Không nhận ghép lẻ RAM/SSD ngoài danh mục</span>
      </div>
      <div className="grid gap-2.5 sm:grid-cols-2">
        {visibleVariants.map(opt => {
          const isSelected = opt.sku === selectedSku
          const outOfStock = opt.inventory.availableQty <= 0
          const inactive = !opt.active
          return (
            <button
              key={opt.id}
              type="button"
              onClick={() => onSelect(opt.sku)}
              className={`rounded-xl border p-3.5 text-left transition cursor-pointer ${
                isSelected
                  ? 'border-blue-600 bg-blue-50/80 ring-1 ring-blue-600'
                  : outOfStock || inactive
                    ? 'border-slate-200 bg-slate-50 opacity-70 hover:border-slate-300'
                    : 'border-slate-200 bg-white hover:border-blue-400'
              }`}
            >
              <div className="flex items-center justify-between gap-2">
                <span className="text-sm font-bold text-slate-900">
                  {opt.ramGb} GB / {formatSsd(opt.ssdGb)}
                </span>
                <SkuTag sku={opt.sku} />
              </div>
              <p className="mt-1 truncate text-[11px] text-slate-500">
                {opt.cpuModel} · {opt.gpuModel} · {opt.color}
              </p>
              <div className="mt-2 flex items-center justify-between text-xs">
                <MoneyText
                  amount={opt.price}
                  className={outOfStock || inactive ? 'text-slate-400 line-through' : 'text-blue-700'}
                />
                <span
                  className={
                    inactive
                      ? 'font-semibold text-slate-500'
                      : outOfStock
                        ? 'font-semibold text-rose-600'
                        : opt.inventory.availableQty === 1
                          ? 'font-semibold text-amber-700'
                          : 'font-semibold text-emerald-700'
                  }
                >
                  {inactive
                    ? 'Ngừng bán'
                    : outOfStock
                      ? 'Tạm hết hàng'
                      : opt.inventory.availableQty === 1
                        ? 'Chỉ còn 1 máy'
                        : `Còn ${opt.inventory.availableQty} máy`}
                </span>
              </div>
            </button>
          )
        })}
      </div>
    </div>
  )
}
