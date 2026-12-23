import { Package, Receipt, PackageCheck } from 'lucide-react'
import { FeaturePage, type FeatureRoute } from '../../shared/components/FeaturePage'

// TV1 · Giao diện / TV3 · Vòng đời đơn, giao nhận và bảo hành
export const orderRoutes: FeatureRoute[] = [
  {
    path: '/orders',
    element: <FeaturePage title="Đơn hàng" module="order" />,
    handle: { title: 'Đơn hàng', icon: Package },
  },
  {
    path: '/orders/:id',
    element: <FeaturePage title="Chi tiết đơn" module="order" />,
    handle: { title: 'Chi tiết đơn', icon: Receipt },
  },
  {
    path: '/admin/orders',
    element: <FeaturePage title="Xử lý đơn hàng" module="order" />,
    handle: { title: 'Xử lý đơn hàng', icon: PackageCheck },
  },
]
