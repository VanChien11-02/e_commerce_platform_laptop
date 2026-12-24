import { Link } from 'react-router-dom'
import { Badge, MoneyText, SkuTag } from '../../../shared/ui'
import { formatSsd } from '../../../shared/utils/format'
import type { CatalogProductMatch } from '../types'

export function ProductCard({ match }: { match: CatalogProductMatch }) {
  const { product, brandName, coverImage, selectedVariant: v, matchedVariantCount } = match

  return (
    <Link
      to={`/products/${product.slug}?sku=${encodeURIComponent(v.sku)}`}
      className="group flex flex-col justify-between rounded-2xl border border-slate-200 bg-white p-4 shadow-xs transition hover:-translate-y-0.5 hover:border-blue-400 hover:shadow-md"
    >
      <div>
        <div className="mb-3 flex items-center justify-between gap-2 text-xs">
          <div className="flex items-center gap-1.5">
            <span className="font-bold text-blue-700">{brandName}</span>
            <SkuTag sku={v.sku} />
          </div>
          <Badge tone={v.availableQty === 1 ? 'amber' : 'emerald'}>
            {v.availableQty === 1 ? 'Chỉ còn 1 máy' : `Còn ${v.availableQty} máy`}
          </Badge>
        </div>

        <div className="mb-3 overflow-hidden rounded-xl border border-slate-100 bg-slate-50">
          <img
            src={coverImage}
            alt={product.name}
            className="aspect-[16/10] w-full object-cover transition duration-300 group-hover:scale-[1.03]"
          />
        </div>

        <h3 className="text-base font-bold text-slate-900 group-hover:text-blue-700">{product.name}</h3>
        <p className="mt-0.5 text-xs text-slate-500">
          {matchedVariantCount > 1
            ? `Khớp ${matchedVariantCount} phiên bản · mở sẵn ${v.sku}`
            : `Phiên bản khớp bộ lọc: ${v.sku}`}
        </p>

        {/* Fixed-order specs for effortless cross-card comparison */}
        <dl className="mt-3 grid grid-cols-2 gap-x-3 gap-y-2 border-t border-slate-100 pt-3 text-xs">
          <div>
            <dt className="text-[10px] uppercase text-slate-400">CPU</dt>
            <dd className="truncate font-semibold text-slate-800">{v.cpuModel}</dd>
          </div>
          <div>
            <dt className="text-[10px] uppercase text-slate-400">RAM / SSD</dt>
            <dd className="font-code font-bold text-slate-900">
              {v.ramGb} GB / {formatSsd(v.ssdGb)}
            </dd>
          </div>
          <div>
            <dt className="text-[10px] uppercase text-slate-400">GPU</dt>
            <dd className="truncate text-slate-700">{v.gpuModel}</dd>
          </div>
          <div>
            <dt className="text-[10px] uppercase text-slate-400">Bảo hành</dt>
            <dd className="text-slate-700">{v.warrantyMonths} tháng</dd>
          </div>
        </dl>
      </div>

      <div className="mt-4 flex items-end justify-between gap-2 border-t border-slate-100 pt-3">
        <div>
          <span className="block text-[10px] text-slate-400">
            {matchedVariantCount > 1 ? 'Giá từ (khớp lọc)' : `Giá cấu hình ${v.sku}`}
          </span>
          <MoneyText amount={v.price} className="text-lg text-blue-700" />
        </div>
        <span className="rounded-lg bg-blue-600 px-3 py-1.5 text-xs font-bold text-white transition group-hover:bg-blue-700">
          Chọn {v.sku} →
        </span>
      </div>
    </Link>
  )
}
