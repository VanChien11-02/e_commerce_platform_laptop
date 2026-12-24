import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Button, EmptyState } from '../../../shared/ui'
import { FilterBar } from '../components/FilterBar'
import { ProductCard } from '../components/ProductCard'
import type { CatalogFilter } from '../types'

export function ProductListPage() {
  useStoreVersion()
  const [searchParams, setSearchParams] = useSearchParams()
  const [filter, setFilter] = useState<CatalogFilter>(() => ({
    q: searchParams.get('q') ?? undefined,
    ramGb: searchParams.get('ram') ? Number(searchParams.get('ram')) : undefined,
    ssdGb: searchParams.get('ssd') ? Number(searchParams.get('ssd')) : undefined,
    sort: 'price_asc',
  }))

  useEffect(() => {
    const qParam = searchParams.get('q') ?? undefined
    const ramParam = searchParams.get('ram') ? Number(searchParams.get('ram')) : undefined
    const ssdParam = searchParams.get('ssd') ? Number(searchParams.get('ssd')) : undefined
    setFilter(prev => ({
      ...prev,
      q: qParam,
      ramGb: ramParam,
      ssdGb: ssdParam,
    }))
  }, [searchParams])

  const matches = mockStore.filterCatalogProducts(filter)

  const handleReset = () => {
    setFilter({ sort: 'price_asc' })
    setSearchParams({})
  }

  return (
    <div className="container-app space-y-6 py-8">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-extrabold text-slate-900">Danh sách laptop theo cấu hình (SKU)</h1>
          <p className="mt-1 text-sm text-slate-600">
            Mỗi thẻ hiển thị đúng phiên bản còn hàng rẻ nhất khớp đồng thời toàn bộ tiêu chí lọc.
          </p>
        </div>
        <div className="flex flex-wrap gap-2 text-xs">
          <Button
            size="sm"
            variant={filter.ramGb === 32 && !filter.ssdGb ? 'primary' : 'outline'}
            onClick={() => setFilter({ ramGb: 32, sort: 'price_asc' })}
          >
            Thử: RAM 32 GB
          </Button>
          <Button
            size="sm"
            variant={filter.ramGb === 32 && filter.maxPrice === 17_000_000 ? 'primary' : 'outline'}
            onClick={() => setFilter({ ramGb: 32, maxPrice: 17_000_000, sort: 'price_asc' })}
          >
            Thử: RAM 32 GB &amp; &lt; 17tr
          </Button>
          <Button
            size="sm"
            variant={filter.ramGb === 32 && filter.ssdGb === 1024 ? 'primary' : 'outline'}
            onClick={() => setFilter({ ramGb: 32, ssdGb: 1024, sort: 'price_asc' })}
          >
            Thử: RAM 32 GB + SSD 1 TB
          </Button>
        </div>
      </div>

      <FilterBar filter={filter} totalMatches={matches.length} onChange={setFilter} onReset={handleReset} />

      {matches.length === 0 ? (
        <EmptyState
          title="Không tìm thấy laptop khớp đồng thời mọi điều kiện"
          description="Giữ nguyên các tiêu chí lọc đang bật để bạn dễ nới rộng ngân sách hoặc bỏ bớt một thông số."
          action={<Button onClick={handleReset}>Bỏ toàn bộ điều kiện lọc</Button>}
        />
      ) : (
        <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
          {matches.map(m => (
            <ProductCard key={m.product.id} match={m} />
          ))}
        </div>
      )}
    </div>
  )
}
