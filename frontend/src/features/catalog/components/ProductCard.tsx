import { Link } from 'react-router-dom'
import { Badge, MoneyText, SkuTag } from '../../../shared/ui'
import { formatSsd } from '../../../shared/utils/format'
import type { CatalogProductMatch } from '../types'
import { PRODUCT_IMAGE_FALLBACK, handleImageError } from '../viewModel'

export function ProductCard({ match }: { match: CatalogProductMatch }) {
  const coverSrc = match.coverImageUrl || PRODUCT_IMAGE_FALLBACK

  return (
    <Link
      to={`/products/${match.slug}?sku=${encodeURIComponent(match.selectedSku)}&variantId=${match.selectedVariantId}`}
      className="group flex flex-col justify-between rounded-2xl border border-slate-200 bg-white p-4 shadow-xs transition-all duration-200 hover:-translate-y-0.5 hover:border-blue-400 hover:shadow-md focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500/60 focus-visible:ring-offset-2"
    >
      <div>
        <div className="mb-3 flex items-center justify-between gap-2 text-xs">
          <div className="flex items-center gap-1.5">
            <span className="font-bold text-blue-700">{match.brandName}</span>
            <SkuTag sku={match.selectedSku} />
          </div>
          <Badge tone={match.availableQty === 1 ? 'amber' : 'emerald'}>
            {match.availableQty === 1 ? 'Chỉ còn 1 máy' : `Còn ${match.availableQty} máy`}
          </Badge>
        </div>

        <div className="mb-3 overflow-hidden rounded-xl border border-slate-100 bg-slate-50">
          <img
            src={coverSrc}
            alt={match.name}
            loading="lazy"
            decoding="async"
            onError={handleImageError}
            className="aspect-[16/10] w-full object-cover transition-transform duration-300 ease-out group-hover:scale-[1.03]"
          />
        </div>

        <h3 className="text-base font-bold text-slate-900 transition-colors group-hover:text-blue-700">{match.name}</h3>
        <p className="mt-0.5 text-xs text-slate-500">
          {match.matchingVariantCount > 1
            ? `Khớp ${match.matchingVariantCount} phiên bản · mở sẵn ${match.selectedSku}`
            : `Phiên bản khớp bộ lọc: ${match.selectedSku}`}
        </p>

        <dl className="mt-3 grid grid-cols-2 gap-x-3 gap-y-2 border-t border-slate-100 pt-3 text-xs">
          <div>
            <dt className="text-[11px] font-medium uppercase tracking-wide text-slate-500">CPU</dt>
            <dd className="truncate font-semibold text-slate-800">{match.cpuModel}</dd>
          </div>
          <div>
            <dt className="text-[11px] font-medium uppercase tracking-wide text-slate-500">RAM / SSD</dt>
            <dd className="font-code font-bold text-slate-900">
              {match.ramGb} GB / {formatSsd(match.ssdGb)}
            </dd>
          </div>
          <div>
            <dt className="text-[11px] font-medium uppercase tracking-wide text-slate-500">GPU</dt>
            <dd className="truncate text-slate-700">{match.gpuModel}</dd>
          </div>
          <div>
            <dt className="text-[11px] font-medium uppercase tracking-wide text-slate-500">Bảo hành</dt>
            <dd className="text-slate-700">{match.warrantyMonths} tháng</dd>
          </div>
        </dl>
      </div>

      <div className="mt-4 flex items-end justify-between gap-2 border-t border-slate-100 pt-3">
        <div>
          <span className="block text-[11px] font-medium text-slate-500">
            {match.matchingVariantCount > 1 ? 'Giá từ (khớp lọc)' : `Giá cấu hình ${match.selectedSku}`}
          </span>
          <MoneyText amount={match.displayPrice} className="text-lg text-blue-700" />
        </div>
        <span className="rounded-lg bg-blue-600 px-3 py-1.5 text-xs font-bold text-white transition-colors group-hover:bg-blue-700">
          Chọn {match.selectedSku} →
        </span>
      </div>
    </Link>
  )
}
