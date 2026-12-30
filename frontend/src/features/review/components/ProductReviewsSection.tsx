import { useQuery } from '@tanstack/react-query'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Card, ErrorBanner, SkuTag } from '../../../shared/ui'
import { formatDateVN } from '../../../shared/utils/format'
import { fetchProductReviews, fetchProductReviewSummary } from '../api'
import { StarRating } from './StarRating'

/**
 * TV3 · Khối hiển thị đánh giá đã xác thực (chỉ khách đã giao thành công mới được gửi).
 */
export function ProductReviewsSection({ productId }: { productId: number }) {
  const storeVersion = useStoreVersion()
  const mockVersion = isModuleMockEnabled('review') ? storeVersion : 0

  const { data: reviews = [], isLoading, error } = useQuery({
    queryKey: ['reviews', 'product', productId, mockVersion],
    queryFn: () => fetchProductReviews(productId),
  })

  const { data: summary } = useQuery({
    queryKey: ['reviews', 'product', productId, 'summary', mockVersion],
    queryFn: () => fetchProductReviewSummary(productId),
  })

  const reviewCount = summary?.reviewCount ?? reviews.length
  const avg =
    summary?.averageRating != null
      ? summary.averageRating.toFixed(1)
      : reviews.length > 0
        ? (reviews.reduce((sum, r) => sum + r.rating, 0) / reviews.length).toFixed(1)
        : null

  return (
    <Card className="p-6 space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 pb-3">
        <div>
          <h2 className="text-base font-bold text-slate-900">Đánh giá từ khách đã mua ({reviewCount})</h2>
          <p className="text-xs text-slate-500">Chỉ đơn hàng đã giao thành công mới có quyền gửi đánh giá (1 lượt / dòng đơn).</p>
        </div>
        {avg && (
          <div className="flex items-center gap-2 rounded-xl bg-amber-50 px-3 py-1.5 border border-amber-200">
            <span className="font-code text-base font-extrabold text-amber-700">{avg}</span>
            <StarRating value={Math.round(Number(avg))} size={14} />
          </div>
        )}
      </div>

      {error && <ErrorBanner message={normalizeApiError(error).message} />}

      {isLoading ? (
        <p role="status" className="py-4 text-center text-xs text-slate-500">Đang tải đánh giá sản phẩm…</p>
      ) : reviews.length === 0 ? (
        <p className="py-4 text-center text-xs text-slate-500">Chưa có đánh giá nào cho mẫu laptop này.</p>
      ) : (
        <div className="divide-y divide-slate-100">
          {reviews.map(r => (
            <div key={r.id} className="py-3.5 space-y-1.5">
              <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                <div className="flex items-center gap-2">
                  <span className="font-bold text-slate-900">{r.userName}</span>
                  <SkuTag sku={r.sku} />
                </div>
                <span className="text-slate-400">{formatDateVN(r.createdAt)}</span>
              </div>
              <StarRating value={r.rating} size={14} />
              <p className="text-sm text-slate-700 leading-relaxed">{r.body}</p>
            </div>
          ))}
        </div>
      )}
    </Card>
  )
}
