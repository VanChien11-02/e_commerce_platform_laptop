import { useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, CheckCircle2 } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { isModuleMockEnabled } from '../../../shared/api/featureFlags'
import { normalizeApiError } from '../../../shared/api/httpClient'
import { useAuth } from '../../../shared/auth/AuthContext'
import { useStoreVersion } from '../../../shared/mock/useMockStore'
import { Badge, Button, Card, EmptyState, ErrorBanner, SkuTag, useToast } from '../../../shared/ui'
import { fetchOrderById } from '../../order/api'
import { createOrderItemReview, fetchOrderReviews } from '../api'
import { StarRating } from '../components/StarRating'

export function ReviewPage() {
  const storeVersion = useStoreVersion()
  const { id } = useParams()
  const { user } = useAuth()
  const { toast } = useToast()
  const queryClient = useQueryClient()
  const [ratings, setRatings] = useState<Record<number, number>>({})
  const [bodies, setBodies] = useState<Record<number, string>>({})
  const [error, setError] = useState('')

  const orderId = Number(id)
  const validOrderId = Number.isInteger(orderId) && orderId > 0
  const orderMockVersion = isModuleMockEnabled('order') ? storeVersion : 0
  const reviewMockVersion = isModuleMockEnabled('review') ? storeVersion : 0

  const { data: order, isLoading: orderLoading, error: orderError } = useQuery({
    queryKey: ['orders', 'detail', orderId, user?.id, orderMockVersion],
    queryFn: () => fetchOrderById(orderId, user!.id),
    enabled: Boolean(user) && validOrderId,
  })

  const { data: existingReviews = [], isLoading: reviewsLoading, error: reviewsError } = useQuery({
    queryKey: ['reviews', 'order', orderId, user?.id, reviewMockVersion],
    queryFn: () => fetchOrderReviews(orderId, user!.id),
    enabled: Boolean(user) && Boolean(order),
  })

  if (!user) return null

  if (!validOrderId) {
    return (
      <div className="container-app py-12">
        <EmptyState
          title="Không thể truy cập trang đánh giá"
          description="Mã đơn hàng không hợp lệ."
          action={
            <Link to="/orders">
              <Button>Về danh sách đơn hàng</Button>
            </Link>
          }
        />
      </div>
    )
  }

  if (orderLoading) {
    return (
      <div className="container-app py-12">
        <p role="status" className="text-sm text-slate-500">Đang tải thông tin đơn hàng…</p>
      </div>
    )
  }

  if (orderError || !order) {
    return (
      <div className="container-app py-12">
        <EmptyState
          title="Không thể truy cập trang đánh giá"
          description={orderError ? normalizeApiError(orderError).message : 'Không tìm thấy đơn hàng.'}
          action={
            <Link to="/orders">
              <Button>Về danh sách đơn hàng</Button>
            </Link>
          }
        />
      </div>
    )
  }

  const handleSubmit = async (orderItemId: number) => {
    setError('')
    const rating = ratings[orderItemId] ?? 5
    const body = bodies[orderItemId] ?? ''
    if (!body.trim()) {
      setError('Vui lòng nhập nội dung nhận xét trước khi gửi.')
      return
    }
    try {
      await createOrderItemReview(user.id, order.id, orderItemId, rating, body)
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['reviews'] }),
        queryClient.invalidateQueries({ queryKey: ['orders'] }),
      ])
      toast('Cảm ơn bạn đã gửi đánh giá sản phẩm!', 'success')
    } catch (err) {
      setError(normalizeApiError(err).message)
    }
  }

  return (
    <div className="container-app space-y-6 py-8">
      <div className="flex items-center justify-between gap-2">
        <div>
          <Link to={`/orders/${order.id}`} className="inline-flex items-center gap-1 text-xs font-semibold text-blue-600 hover:underline">
            <ArrowLeft size={14} /> Chi tiết đơn {order.orderCode}
          </Link>
          <h1 className="mt-2 text-2xl font-extrabold text-slate-900">Đánh giá sản phẩm đã mua</h1>
        </div>
        <Badge tone={order.status === 'DELIVERED' ? 'emerald' : 'rose'}>
          {order.status === 'DELIVERED' ? 'Đủ điều kiện đánh giá' : 'Chưa giao thành công'}
        </Badge>
      </div>

      {order.status !== 'DELIVERED' && (
        <ErrorBanner message="Chỉ đơn hàng ở trạng thái Đã giao (DELIVERED) mới được phép gửi đánh giá." />
      )}
      {reviewsError && <ErrorBanner message={normalizeApiError(reviewsError).message} />}
      {error && <ErrorBanner message={error} onDismiss={() => setError('')} />}

      {reviewsLoading ? (
        <p role="status" className="text-sm text-slate-500">Đang tải đánh giá của đơn hàng…</p>
      ) : (
        <div className="space-y-4">
          {order.items.map(item => {
            const reviewed = existingReviews.find(r => r.orderItemId === item.id)
            return (
              <Card key={item.id} className="p-5 space-y-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <h2 className="font-bold text-slate-900">{item.productName}</h2>
                    <SkuTag sku={item.sku} />
                  </div>
                  <span className="text-xs text-slate-500">Số lượng: {item.quantity}</span>
                </div>
                <p className="text-xs text-slate-500">{item.configuration}</p>

                {reviewed ? (
                  <div className="rounded-xl border border-emerald-200 bg-emerald-50 p-3.5 text-sm text-emerald-950 space-y-1">
                    <p className="flex items-center gap-1.5 text-xs font-bold text-emerald-800">
                      <CheckCircle2 size={14} /> Bạn đã đánh giá dòng sản phẩm này
                    </p>
                    <StarRating value={reviewed.rating} size={15} />
                    <p className="text-xs">{reviewed.body}</p>
                  </div>
                ) : (
                  <div className="space-y-3 border-t border-slate-100 pt-3">
                    <div className="flex items-center gap-3 text-xs">
                      <span className="font-semibold text-slate-700">Điểm đánh giá:</span>
                      <StarRating
                        value={ratings[item.id] ?? 5}
                        onChange={v => setRatings(prev => ({ ...prev, [item.id]: v }))}
                        size={20}
                      />
                    </div>
                    <textarea
                      rows={3}
                      disabled={order.status !== 'DELIVERED'}
                      value={bodies[item.id] ?? ''}
                      onChange={e => setBodies(prev => ({ ...prev, [item.id]: e.target.value }))}
                      placeholder="Chia sẻ trải nghiệm về cấu hình, màn hình, thời lượng pin và giao nhận..."
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-blue-500 focus:outline-none disabled:bg-slate-100"
                    />
                    <Button disabled={order.status !== 'DELIVERED'} onClick={() => void handleSubmit(item.id)}>
                      Gửi đánh giá cho {item.sku}
                    </Button>
                  </div>
                )}
              </Card>
            )
          })}
        </div>
      )}
    </div>
  )
}
