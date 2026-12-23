import { ClipboardCheck } from 'lucide-react'
import { FeaturePage, type FeatureRoute } from '../../shared/components/FeaturePage'

// TV1 · Giao diện / TV2 · Tính tiền và điều phối đặt hàng
export const checkoutRoutes: FeatureRoute[] = [
  {
    path: '/checkout',
    element: <FeaturePage title="Đặt hàng" module="checkout" />,
    handle: { title: 'Đặt hàng', icon: ClipboardCheck },
  },
]
