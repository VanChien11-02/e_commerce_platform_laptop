import { Warehouse, Truck } from 'lucide-react'
import { FeaturePage, type FeatureRoute } from '../../shared/components/FeaturePage'

// TV1 · Giao diện / TV5 · Nhà cung cấp, nhập xuất và tồn theo SKU
export const inventoryRoutes: FeatureRoute[] = [
  {
    path: '/admin/inventory',
    element: <FeaturePage title="Tồn kho" module="inventory" />,
    handle: { title: 'Tồn kho', icon: Warehouse },
  },
  {
    path: '/admin/suppliers',
    element: <FeaturePage title="Nhà cung cấp" module="inventory" />,
    handle: { title: 'Nhà cung cấp', icon: Truck },
  },
]
