import { ShoppingBag } from 'lucide-react'
import { FeaturePage, type FeatureRoute } from '../../shared/components/FeaturePage'

// TV1 · Giao diện / TV2 · Các SKU trong giỏ hiện tại
export const cartRoutes: FeatureRoute[] = [
  {
    path: '/cart',
    element: <FeaturePage title="Giỏ hàng" module="cart" />,
    handle: { title: 'Giỏ hàng', icon: ShoppingBag },
  },
]
