import type { RouteObject } from 'react-router-dom'
import { AdminInventoryPage } from './pages/AdminInventoryPage'
import { AdminSuppliersPage } from './pages/AdminSuppliersPage'

// TV1 · Giao diện / TV5 · Nhà cung cấp, nhập xuất và tồn theo SKU
export const inventoryRoutes: RouteObject[] = [
  { path: '/admin/inventory', element: <AdminInventoryPage /> },
  { path: '/admin/suppliers', element: <AdminSuppliersPage /> },
]
