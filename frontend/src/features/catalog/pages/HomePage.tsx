import { ArrowRight, Clock, Eye, ShieldCheck, Truck } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { useAuth } from '../../../shared/auth/AuthContext'
import { canOpen } from '../../../shared/auth/moduleAccess'
import { mockStore } from '../../../shared/mock/mockStore'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Button, Card, EmptyState } from '../../../shared/ui'
import { FilterBar } from '../components/FilterBar'
import { ProductCard } from '../components/ProductCard'
import { StudioLaptopHero } from '../components/StudioLaptopHero'
import type { CatalogFilter } from '../types'

export function HomePage() {
  useStoreVersion()
  const { user } = useAuth()
  const showCheckout = user?.role !== 'ADMIN' && canOpen('checkout')
  const showPromo = showCheckout && isModuleMockEnabled('auth') && canOpen('voucher')
  const showPayment = showCheckout && canOpen('payment')
  const [filter, setFilter] = useState<CatalogFilter>({ sort: 'price_asc' })
  const matches = mockStore.filterCatalogProducts(filter)

  return (
    <div>
      <StudioLaptopHero showPromo={showPromo} />

      <div id="home-catalog" className="container-app scroll-mt-(--store-header) space-y-8 py-8">
        {/* Quick trust strip */}
        <div className="grid gap-3 sm:grid-cols-3">
          <Card className="flex items-start gap-3 p-4">
            <span className="rounded-xl bg-blue-50 p-2.5 text-blue-600">
              <ShieldCheck size={20} />
            </span>
            <div className="text-xs">
              <p className="font-bold text-slate-900">Bán đúng cấu hình nguyên bộ (SKU)</p>
              <p className="mt-0.5 text-slate-600">Mọi bộ lọc khớp đồng thời trên cùng 1 SKU còn hàng.</p>
            </div>
          </Card>
          <Card className="flex items-start gap-3 p-4">
            <span className="rounded-xl bg-blue-50 p-2.5 text-blue-600">
              {showPayment ? <Clock size={20} /> : <Eye size={20} />}
            </span>
            <div className="text-xs">
              <p className="font-bold text-slate-900">{showPayment ? 'COD cả ngày · QR 08:00–20:30' : 'Danh mục mẫu · chỉ xem'}</p>
              <p className="mt-0.5 text-slate-600">
                {showPayment
                  ? 'QR giữ máy 30 phút sau khi khóa đủ kho. COD giữ khi xác nhận.'
                  : 'Lọc theo RAM và SSD, sau đó chọn máy để xem cấu hình và giá tham khảo.'}
              </p>
            </div>
          </Card>
          <Card className="flex items-start gap-3 p-4">
            <span className="rounded-xl bg-blue-50 p-2.5 text-blue-600">
              <Truck size={20} />
            </span>
            <div className="text-xs">
              <p className="font-bold text-slate-900">Bảo hành tính từ ngày giao hàng</p>
              <p className="mt-0.5 text-slate-600">Tra cứu hạn bảo hành từng dòng đơn kèm mã đơn &amp; SKU.</p>
            </div>
          </Card>
        </div>

        <div className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-xl font-extrabold text-slate-900">Tìm &amp; lọc laptop theo cấu hình SKU</h2>
              <p className="text-xs text-slate-500">
                Thử lọc RAM 32 GB hoặc RAM 32 GB + SSD 1 TB để kiểm chứng lọc chuẩn từng SKU.
              </p>
            </div>
            <Link to="/products" className="inline-flex items-center gap-1 text-xs font-bold text-blue-600 hover:underline">
              Mở trang danh mục đầy đủ <ArrowRight size={14} />
            </Link>
          </div>

          <FilterBar
            filter={filter}
            totalMatches={matches.length}
            onChange={setFilter}
            onReset={() => setFilter({ sort: 'price_asc' })}
          />

          {matches.length === 0 ? (
            <EmptyState
              title="Không có cấu hình nào thỏa đồng thời tất cả điều kiện"
              description="Các tiêu chí lọc vẫn được giữ nguyên để bạn gỡ từng điều kiện — cửa hàng không hiển thị giá của phiên bản khác cấu hình."
              action={
                <Button variant="primary" onClick={() => setFilter({ sort: 'price_asc' })}>
                  Xóa bộ lọc để xem toàn bộ máy còn hàng
                </Button>
              }
            />
          ) : (
            <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
              {matches.map(m => (
                <ProductCard key={m.product.id} match={m} />
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
