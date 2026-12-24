import type { RouteObject } from 'react-router-dom'
import { FeaturePage } from '../../shared/components/FeaturePage'
import { ProductDetailPage } from './pages/ProductDetailPage'
import { ProductListPage } from './pages/ProductListPage'

// TV1 · Giao diện / TV5 · Danh mục, bộ lọc và cấu hình laptop
export const catalogRoutes: RouteObject[] = [
  { path: '/products', element: <ProductListPage /> },
  { path: '/products/:slug', element: <ProductDetailPage /> },
  { path: '/admin/products', element: <FeaturePage title="Sản phẩm" module="catalog" /> },
]
