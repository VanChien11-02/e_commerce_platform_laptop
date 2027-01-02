import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Button, EmptyState, ErrorBanner, ProductGridSkeleton } from '../../../shared/ui'
import {
  fetchCatalogMetadata,
  fetchCatalogProducts,
  readMockCatalogMetadataSync,
  readMockCatalogProductsSync,
} from '../api'
import { FilterBar } from '../components/FilterBar'
import { ProductCard } from '../components/ProductCard'
import type { CatalogFilter } from '../types'
import {
  EMPTY_CATALOG_METADATA,
  catalogQueryKeys,
  formatApiError,
  parsePositiveIntQueryParam,
} from '../viewModel'

export function ProductListPage() {
  useStoreVersion()
  const isMock = isModuleMockEnabled('catalog')
  const [searchParams, setSearchParams] = useSearchParams()
  const [filter, setFilter] = useState<CatalogFilter>(() => ({
    q: searchParams.get('q')?.trim() || undefined,
    ramGb: parsePositiveIntQueryParam(searchParams.get('ram')),
    ssdGb: parsePositiveIntQueryParam(searchParams.get('ssd')),
    sort: 'price_asc',
  }))

  useEffect(() => {
    setFilter(prev => ({
      ...prev,
      q: searchParams.get('q')?.trim() || undefined,
      ramGb: parsePositiveIntQueryParam(searchParams.get('ram')),
      ssdGb: parsePositiveIntQueryParam(searchParams.get('ssd')),
    }))
  }, [searchParams])

  const metadataQuery = useQuery({
    queryKey: catalogQueryKeys.metadata,
    queryFn: fetchCatalogMetadata,
    enabled: !isMock,
    staleTime: 60_000,
  })
  const productsQuery = useQuery({
    queryKey: catalogQueryKeys.products(filter),
    queryFn: () => fetchCatalogProducts(filter),
    enabled: !isMock,
    placeholderData: keepPreviousData,
  })

  const metadata = isMock ? readMockCatalogMetadataSync() : (metadataQuery.data ?? EMPTY_CATALOG_METADATA)
  const matches = isMock ? readMockCatalogProductsSync(filter) : (productsQuery.data ?? [])
  const loadingProducts = !isMock && productsQuery.isPending
  const loadError = !isMock ? (metadataQuery.error ?? productsQuery.error) : null

  const handleFilterChange = (next: CatalogFilter) => {
    setFilter(next)
    const params = new URLSearchParams()
    if (next.q) params.set('q', next.q)
    if (next.ramGb) params.set('ram', String(next.ramGb))
    if (next.ssdGb) params.set('ssd', String(next.ssdGb))
    setSearchParams(params, { replace: true })
  }

  const handleReset = () => {
    setFilter({ sort: 'price_asc' })
    setSearchParams({}, { replace: true })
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
            variant={filter.ramGb === 32 && !filter.ssdGb && !filter.maxPrice ? 'primary' : 'outline'}
            onClick={() => handleFilterChange({ ramGb: 32, sort: 'price_asc' })}
          >
            Thử: RAM 32 GB
          </Button>
          <Button
            size="sm"
            variant={filter.ramGb === 32 && filter.maxPrice === 17_000_000 ? 'primary' : 'outline'}
            onClick={() => handleFilterChange({ ramGb: 32, maxPrice: 17_000_000, sort: 'price_asc' })}
          >
            Thử: RAM 32 GB &amp; &lt; 17tr
          </Button>
          <Button
            size="sm"
            variant={filter.ramGb === 32 && filter.ssdGb === 1024 ? 'primary' : 'outline'}
            onClick={() => handleFilterChange({ ramGb: 32, ssdGb: 1024, sort: 'price_asc' })}
          >
            Thử: RAM 32 GB + SSD 1 TB
          </Button>
        </div>
      </div>

      <FilterBar
        filter={filter}
        metadata={metadata}
        totalMatches={matches.length}
        onChange={handleFilterChange}
        onReset={handleReset}
      />

      {loadError ? (
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex-1">
            <ErrorBanner message={formatApiError(loadError)} />
          </div>
          <Button
            size="sm"
            variant="outline"
            onClick={() => {
              void metadataQuery.refetch()
              void productsQuery.refetch()
            }}
          >
            Thử lại
          </Button>
        </div>
      ) : loadingProducts ? (
        <ProductGridSkeleton label="Đang tải danh sách laptop..." />
      ) : matches.length === 0 ? (
        <EmptyState
          title="Không tìm thấy laptop khớp đồng thời mọi điều kiện"
          description="Giữ nguyên các tiêu chí lọc đang bật để bạn dễ nới rộng ngân sách hoặc bỏ bớt một thông số."
          action={<Button onClick={handleReset}>Bỏ toàn bộ điều kiện lọc</Button>}
        />
      ) : (
        <div
          className={`grid gap-5 transition-opacity duration-200 sm:grid-cols-2 lg:grid-cols-3 ${
            !isMock && productsQuery.isPlaceholderData && productsQuery.isFetching ? 'opacity-65' : ''
          }`}
        >
          {matches.map(m => (
            <ProductCard key={m.productId} match={m} />
          ))}
        </div>
      )}
    </div>
  )
}
