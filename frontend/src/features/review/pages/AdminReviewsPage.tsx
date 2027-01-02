import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Eye, EyeOff, MessageSquare, Search } from 'lucide-react'
import { useState } from 'react'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Badge, Button, Card, EmptyState, ErrorBanner, SkuTag, useToast } from '../../../shared/ui'
import { formatDateTimeVN } from '../../../shared/utils/format'
import { fetchAdminReviews, updateReviewVisibilityAction } from '../api'
import { StarRating } from '../components/StarRating'

type VisibilityFilter = 'ALL' | 'VISIBLE' | 'HIDDEN'

export function AdminReviewsPage() {
  const storeVersion = useStoreVersion()
  const { toast } = useToast()
  const queryClient = useQueryClient()
  const isMock = isModuleMockEnabled('review')

  const [visibilityFilter, setVisibilityFilter] = useState<VisibilityFilter>('ALL')
  const [keyword, setKeyword] = useState('')
  const [busyId, setBusyId] = useState<number | null>(null)

  const visibleParam = visibilityFilter === 'ALL' ? undefined : visibilityFilter === 'VISIBLE'

  const reviewsQuery = useQuery({
    queryKey: ['admin', 'reviews', visibilityFilter, isMock ? storeVersion : 'real'],
    queryFn: () => fetchAdminReviews({ visible: visibleParam }),
  })

  const toggleMutation = useMutation({
    mutationFn: ({ id, visible }: { id: number; visible: boolean }) => updateReviewVisibilityAction(id, visible),
    onMutate: ({ id }) => setBusyId(id),
    onSuccess: updated => {
      toast(
        updated.visible
          ? `Đã hiển thị lại đánh giá #${updated.id}.`
          : `Đã ẩn đánh giá #${updated.id} khỏi trang sản phẩm.`,
        'success',
      )
      void queryClient.invalidateQueries({ queryKey: ['admin', 'reviews'] })
      void queryClient.invalidateQueries({ queryKey: ['reviews'] })
    },
    onError: err => {
      toast(normalizeApiError(err).message, 'error')
    },
    onSettled: () => setBusyId(null),
  })

  const allReviews = reviewsQuery.data ?? []
  const q = keyword.trim().toLowerCase()
  const filtered = q
    ? allReviews.filter(
        r =>
          r.userName.toLowerCase().includes(q) ||
          r.sku.toLowerCase().includes(q) ||
          r.body.toLowerCase().includes(q) ||
          String(r.productId).includes(q),
      )
    : allReviews

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-extrabold text-slate-900">Quản lý đánh giá sản phẩm</h1>
        <p className="mt-1 text-xs text-slate-500">
          Kiểm duyệt các đánh giá từ đơn hàng đã giao. Đánh giá bị ẩn sẽ không hiển thị công khai và không tính vào điểm trung bình sản phẩm.
        </p>
      </div>

      <Card className="p-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap gap-2">
          {(
            [
              ['ALL', 'Tất cả'],
              ['VISIBLE', 'Đang hiển thị'],
              ['HIDDEN', 'Đã ẩn'],
            ] as const
          ).map(([value, label]) => (
            <button
              key={value}
              type="button"
              onClick={() => setVisibilityFilter(value)}
              className={`rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer transition ${
                visibilityFilter === value
                  ? 'bg-blue-600 text-white'
                  : 'border border-slate-200 bg-white text-slate-600 hover:bg-slate-50'
              }`}
            >
              {label}
            </button>
          ))}
        </div>

        <div className="relative w-full sm:w-72">
          <Search size={14} className="pointer-events-none absolute top-1/2 left-3 -translate-y-1/2 text-slate-400" />
          <input
            type="search"
            value={keyword}
            onChange={e => setKeyword(e.target.value)}
            placeholder="Tìm theo tên khách, SKU, nội dung..."
            className="w-full rounded-xl border border-slate-200 bg-white py-2 pr-3 pl-8 text-xs focus:border-blue-500 focus:outline-none"
          />
        </div>
      </Card>

      {reviewsQuery.error && (
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex-1">
            <ErrorBanner message={normalizeApiError(reviewsQuery.error).message} />
          </div>
          <Button size="sm" variant="outline" onClick={() => void reviewsQuery.refetch()}>
            Thử lại
          </Button>
        </div>
      )}

      {reviewsQuery.isPending ? (
        <p role="status" className="py-12 text-center text-sm text-slate-500">
          Đang tải danh sách đánh giá...
        </p>
      ) : filtered.length === 0 ? (
        <EmptyState
          icon={<MessageSquare size={24} />}
          title="Chưa có đánh giá phù hợp"
          description="Khi khách hàng hoàn tất đơn giao thành công và gửi đánh giá, nội dung sẽ xuất hiện tại đây để kiểm duyệt."
        />
      ) : (
        <div className="space-y-3">
          {filtered.map(review => (
            <Card key={review.id} className="p-4 flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
              <div className="space-y-1.5 min-w-0 flex-1">
                <div className="flex flex-wrap items-center gap-2 text-xs">
                  <span className="font-bold text-slate-900">{review.userName}</span>
                  <SkuTag sku={review.sku} />
                  <Badge tone={review.visible ? 'emerald' : 'slate'}>
                    {review.visible ? 'Đang hiển thị' : 'Đã ẩn'}
                  </Badge>
                  <span className="text-slate-400">
                    Đơn #{review.orderId} · SP #{review.productId} · {formatDateTimeVN(review.createdAt)}
                  </span>
                </div>
                <StarRating value={review.rating} size={14} />
                <p className="text-sm text-slate-700 leading-relaxed break-words">{review.body}</p>
              </div>

              <div className="shrink-0 flex items-center gap-2">
                <Button
                  size="sm"
                  variant={review.visible ? 'outline' : 'primary'}
                  disabled={busyId === review.id}
                  onClick={() => toggleMutation.mutate({ id: review.id, visible: !review.visible })}
                >
                  {review.visible ? (
                    <>
                      <EyeOff size={14} /> Ẩn đánh giá
                    </>
                  ) : (
                    <>
                      <Eye size={14} /> Hiện lại
                    </>
                  )}
                </Button>
              </div>
            </Card>
          ))}
        </div>
      )}
    </div>
  )
}
