import { SlidersHorizontal, X } from 'lucide-react'
import type { CatalogFilter, CatalogMetadata } from '../types'
import { formatCpuLabel } from '../viewModel'

const PRICE_RANGES = [
  { label: 'Tất cả mức giá', min: undefined, max: undefined },
  { label: 'Dưới 15 triệu', min: undefined, max: 15_000_000 },
  { label: 'Dưới 17 triệu', min: undefined, max: 17_000_000 },
  { label: 'Dưới 18 triệu', min: undefined, max: 18_000_000 },
  { label: '15 – 22 triệu', min: 15_000_000, max: 22_000_000 },
  { label: 'Từ 22 triệu trở lên', min: 22_000_000, max: undefined },
]

export function FilterBar({
  filter,
  metadata,
  totalMatches,
  onChange,
  onReset,
}: {
  filter: CatalogFilter
  metadata: CatalogMetadata
  totalMatches: number
  onChange: (next: CatalogFilter) => void
  onReset: () => void
}) {
  const { brands, categories, cpus } = metadata

  const activeChips: Array<{ label: string; clear: () => void }> = []
  if (filter.q) activeChips.push({ label: `Từ khóa: "${filter.q}"`, clear: () => onChange({ ...filter, q: undefined }) })
  if (filter.brandId) {
    const b = brands.find(x => x.id === filter.brandId)
    if (b) activeChips.push({ label: `Hãng: ${b.name}`, clear: () => onChange({ ...filter, brandId: undefined }) })
  }
  if (filter.categoryId) {
    const c = categories.find(x => x.id === filter.categoryId)
    if (c) activeChips.push({ label: `Nhóm: ${c.name}`, clear: () => onChange({ ...filter, categoryId: undefined }) })
  }
  if (filter.minPrice !== undefined || filter.maxPrice !== undefined) {
    const label =
      filter.minPrice && filter.maxPrice
        ? `${filter.minPrice / 1_000_000}tr – ${filter.maxPrice / 1_000_000}tr`
        : filter.maxPrice
          ? `< ${filter.maxPrice / 1_000_000} triệu`
          : `≥ ${filter.minPrice! / 1_000_000} triệu`
    activeChips.push({ label: `Giá: ${label}`, clear: () => onChange({ ...filter, minPrice: undefined, maxPrice: undefined }) })
  }
  if (filter.cpuId) {
    const cpu = cpus.find(x => x.id === filter.cpuId)
    if (cpu) activeChips.push({ label: `CPU: ${formatCpuLabel(cpu)}`, clear: () => onChange({ ...filter, cpuId: undefined }) })
  }
  if (filter.ramGb) activeChips.push({ label: `RAM: ${filter.ramGb} GB`, clear: () => onChange({ ...filter, ramGb: undefined }) })
  if (filter.ssdGb) {
    activeChips.push({
      label: `SSD: ${filter.ssdGb >= 1024 ? '1 TB' : `${filter.ssdGb} GB`}`,
      clear: () => onChange({ ...filter, ssdGb: undefined }),
    })
  }
  if (filter.gpuType) {
    activeChips.push({
      label: `GPU: ${filter.gpuType === 'DEDICATED' ? 'Card rời' : 'Tích hợp'}`,
      clear: () => onChange({ ...filter, gpuType: undefined }),
    })
  }

  const priceSelectValue = `${filter.minPrice ?? ''}-${filter.maxPrice ?? ''}`

  return (
    <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-xs space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
        <div className="flex items-center gap-2 font-bold text-slate-900">
          <SlidersHorizontal size={15} className="text-blue-600" />
          <span>Bộ lọc đồng thời trên cùng một SKU còn hàng</span>
        </div>
        <div className="flex items-center gap-3 text-slate-600">
          <span>
            Hiển thị <strong className="text-slate-900">{totalMatches}</strong> mẫu phù hợp
          </span>
          <select
            aria-label="Sắp xếp theo giá"
            value={filter.sort ?? 'price_asc'}
            onChange={e => onChange({ ...filter, sort: e.target.value as 'price_asc' | 'price_desc' })}
            className="cursor-pointer rounded-lg border border-slate-300 bg-slate-50 px-2.5 py-1.5 text-xs font-semibold text-slate-800 transition-colors hover:border-slate-400 focus:border-blue-500 focus:bg-white focus:outline-none"
          >
            <option value="price_asc">Giá tăng dần</option>
            <option value="price_desc">Giá giảm dần</option>
          </select>
        </div>
      </div>

      <div className="grid grid-cols-2 gap-2 sm:grid-cols-3 lg:grid-cols-7">
        <select
          aria-label="Lọc theo hãng"
          value={filter.brandId ?? ''}
          onChange={e => onChange({ ...filter, brandId: e.target.value ? Number(e.target.value) : undefined })}
          className="cursor-pointer rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-medium text-slate-800 transition-colors hover:border-slate-300 focus:border-blue-500 focus:bg-white focus:outline-none"
        >
          <option value="">Tất cả hãng</option>
          {brands.map(b => (
            <option key={b.id} value={b.id}>
              {b.name}
            </option>
          ))}
        </select>

        <select
          aria-label="Lọc theo nhu cầu hoặc danh mục"
          value={filter.categoryId ?? ''}
          onChange={e => onChange({ ...filter, categoryId: e.target.value ? Number(e.target.value) : undefined })}
          className="cursor-pointer rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-medium text-slate-800 transition-colors hover:border-slate-300 focus:border-blue-500 focus:bg-white focus:outline-none"
        >
          <option value="">Nhu cầu / Danh mục</option>
          {categories.map(c => (
            <option key={c.id} value={c.id}>
              {c.name}
            </option>
          ))}
        </select>

        <select
          aria-label="Lọc theo mức giá"
          value={priceSelectValue}
          onChange={e => {
            const [minStr, maxStr] = e.target.value.split('-')
            onChange({
              ...filter,
              minPrice: minStr ? Number(minStr) : undefined,
              maxPrice: maxStr ? Number(maxStr) : undefined,
            })
          }}
          className="cursor-pointer rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-medium text-slate-800 transition-colors hover:border-slate-300 focus:border-blue-500 focus:bg-white focus:outline-none"
        >
          {PRICE_RANGES.map(r => (
            <option key={r.label} value={`${r.min ?? ''}-${r.max ?? ''}`}>
              {r.label}
            </option>
          ))}
        </select>

        <select
          aria-label="Lọc theo CPU"
          value={filter.cpuId ?? ''}
          onChange={e => onChange({ ...filter, cpuId: e.target.value ? Number(e.target.value) : undefined })}
          className="cursor-pointer rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-medium text-slate-800 transition-colors hover:border-slate-300 focus:border-blue-500 focus:bg-white focus:outline-none"
        >
          <option value="">Tất cả CPU</option>
          {cpus.map(c => (
            <option key={c.id} value={c.id}>
              {formatCpuLabel(c)}
            </option>
          ))}
        </select>

        <select
          aria-label="Lọc theo dung lượng RAM"
          value={filter.ramGb ?? ''}
          onChange={e => onChange({ ...filter, ramGb: e.target.value ? Number(e.target.value) : undefined })}
          className="cursor-pointer rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-medium text-slate-800 transition-colors hover:border-slate-300 focus:border-blue-500 focus:bg-white focus:outline-none"
        >
          <option value="">Tất cả RAM</option>
          <option value="8">RAM 8 GB</option>
          <option value="16">RAM 16 GB</option>
          <option value="32">RAM 32 GB</option>
        </select>

        <select
          aria-label="Lọc theo dung lượng SSD"
          value={filter.ssdGb ?? ''}
          onChange={e => onChange({ ...filter, ssdGb: e.target.value ? Number(e.target.value) : undefined })}
          className="cursor-pointer rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-medium text-slate-800 transition-colors hover:border-slate-300 focus:border-blue-500 focus:bg-white focus:outline-none"
        >
          <option value="">Tất cả SSD</option>
          <option value="512">SSD 512 GB</option>
          <option value="1024">SSD 1 TB</option>
        </select>

        <select
          aria-label="Lọc theo loại GPU"
          value={filter.gpuType ?? ''}
          onChange={e =>
            onChange({
              ...filter,
              gpuType: (e.target.value || undefined) as 'INTEGRATED' | 'DEDICATED' | undefined,
            })
          }
          className="col-span-2 cursor-pointer rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-medium text-slate-800 transition-colors hover:border-slate-300 focus:border-blue-500 focus:bg-white focus:outline-none sm:col-span-1"
        >
          <option value="">Tất cả GPU</option>
          <option value="INTEGRATED">Đồ họa tích hợp</option>
          <option value="DEDICATED">Card rời RTX</option>
        </select>
      </div>

      {activeChips.length > 0 && (
        <div className="flex flex-wrap items-center gap-2 border-t border-slate-100 pt-2.5 text-xs">
          <span className="font-semibold text-slate-500">Đang lọc:</span>
          {activeChips.map(chip => (
            <button
              key={chip.label}
              type="button"
              onClick={chip.clear}
              className="inline-flex items-center gap-1 rounded-full border border-blue-200 bg-blue-50 px-2.5 py-1 font-semibold text-blue-700 hover:bg-blue-100 cursor-pointer"
            >
              {chip.label}
              <X size={13} />
            </button>
          ))}
          <button type="button" onClick={onReset} className="ml-1 font-semibold text-slate-500 hover:text-rose-600 cursor-pointer">
            Xóa tất cả
          </button>
        </div>
      )}
    </div>
  )
}
