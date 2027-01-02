import { ArrowRight, CheckCircle2, Cpu, HardDrive, Monitor } from 'lucide-react'
import { Link } from 'react-router-dom'
import { formatSsd, formatVnd } from '../../../shared/utils/format'
import { PRODUCT_IMAGE_FALLBACK, formatWeightGrams, handleImageError } from '../../catalog/viewModel'
import type { RecommendedProduct } from '../types'

interface AiProductCardProps {
  product: RecommendedProduct
  onNavigate?: () => void
}

export function AiProductCard({ product, onNavigate }: AiProductCardProps) {
  const imageSrc = product.imageUrl || PRODUCT_IMAGE_FALLBACK
  const hasDiscount = product.salePrice !== null && product.salePrice < product.listPrice

  return (
    <div className="overflow-hidden rounded-xl border border-slate-200 bg-white shadow-xs transition hover:border-blue-300 hover:shadow-sm">
      <div className="flex gap-3 p-2.5">
        <div className="h-20 w-24 shrink-0 overflow-hidden rounded-lg border border-slate-100 bg-slate-50">
          <img
            src={imageSrc}
            alt={product.name}
            onError={handleImageError}
            className="h-full w-full object-cover"
          />
        </div>

        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-1.5 text-[10px]">
            <span className="font-bold text-blue-700">{product.brandName}</span>
            <span className="font-code rounded bg-slate-100 px-1.5 py-0.5 font-semibold text-slate-700">
              {product.sku}
            </span>
            <span
              className={`rounded-full px-1.5 py-0.5 font-semibold ${
                product.inStock
                  ? 'bg-emerald-50 text-emerald-700'
                  : 'bg-amber-50 text-amber-700'
              }`}
            >
              {product.inStock ? `Còn ${product.availableQty}` : 'Tạm hết hàng'}
            </span>
          </div>

          <h4 className="mt-1 truncate text-xs font-extrabold text-slate-900" title={product.name}>
            {product.name}
          </h4>

          <div className="mt-1 flex flex-wrap items-baseline gap-1.5">
            <span className="font-code text-sm font-extrabold text-blue-700">
              {formatVnd(product.effectivePrice)}
            </span>
            {hasDiscount && (
              <>
                <span className="font-code text-[11px] text-slate-400 line-through">
                  {formatVnd(product.listPrice)}
                </span>
                {product.discountPercent > 0 && (
                  <span className="rounded bg-rose-50 px-1 py-0.5 text-[10px] font-bold text-rose-600">
                    -{product.discountPercent}%
                  </span>
                )}
              </>
            )}
          </div>
        </div>
      </div>

      <div className="grid grid-cols-1 gap-1 border-t border-slate-100 bg-slate-50/70 px-2.5 py-2 text-[11px] text-slate-600">
        <div className="flex items-center gap-1.5 truncate">
          <Cpu size={12} className="shrink-0 text-blue-600" />
          <span className="truncate font-medium text-slate-800">{product.cpu}</span>
        </div>
        <div className="flex items-center gap-1.5 truncate">
          <HardDrive size={12} className="shrink-0 text-blue-600" />
          <span className="truncate">
            RAM {product.ramGb} GB · {formatSsd(product.ssdGb)} · {product.gpu}
          </span>
        </div>
        {(product.screen || product.weightGrams) && (
          <div className="flex items-center gap-1.5 truncate">
            <Monitor size={12} className="shrink-0 text-blue-600" />
            <span className="truncate">
              {product.screen ?? 'Màn hình chuẩn'}
              {product.weightGrams ? ` · ${formatWeightGrams(product.weightGrams)}` : ''}
            </span>
          </div>
        )}
      </div>

      {product.matchReasons.length > 0 && (
        <div className="border-t border-slate-100 px-2.5 py-2">
          <p className="flex items-start gap-1.5 text-[11px] leading-snug text-slate-700">
            <CheckCircle2 size={12} className="mt-0.5 shrink-0 text-emerald-600" />
            <span>{product.matchReasons[0]}</span>
          </p>
        </div>
      )}

      <div className="border-t border-slate-100 px-2.5 py-2">
        <Link
          to={product.productUrl}
          onClick={onNavigate}
          className="inline-flex w-full items-center justify-center gap-1.5 rounded-lg bg-blue-600 px-3 py-1.5 text-[11px] font-bold text-white transition hover:bg-blue-700"
        >
          <span>Xem chi tiết sản phẩm</span>
          <ArrowRight size={12} />
        </Link>
      </div>
    </div>
  )
}
