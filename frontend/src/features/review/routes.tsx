import { Star } from 'lucide-react'
import { FeaturePage, type FeatureRoute } from '../../shared/components/FeaturePage'

// TV1 · Giao diện / TV3 · Đánh giá theo dòng đơn đã giao
export const reviewRoutes: FeatureRoute[] = [
  {
    path: '/orders/:id/review',
    element: <FeaturePage title="Đánh giá" module="review" />,
    handle: { title: 'Đánh giá', icon: Star },
  },
]
