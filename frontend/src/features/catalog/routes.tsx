import { Laptop, Monitor } from 'lucide-react'
import { FeaturePage, type FeatureRoute } from '../../shared/components/FeaturePage'

// TV1 · Giao diện / TV5 · Danh mục, bộ lọc và cấu hình laptop
export const catalogRoutes: FeatureRoute[] = [
  {
    path: '/products',
    element: <FeaturePage title="Danh sách laptop" module="catalog" />,
    handle: { title: 'Danh sách laptop', icon: Laptop },
  },
  {
    path: '/products/:slug',
    element: <FeaturePage title="Chi tiết laptop" module="catalog" />,
    handle: { title: 'Chi tiết laptop', icon: Monitor },
  },
  {
    path: '/admin/products',
    element: <FeaturePage title="Sản phẩm" module="catalog" />,
    handle: { title: 'Sản phẩm', icon: Laptop },
  },
]
