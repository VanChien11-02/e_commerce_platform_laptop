import type { RouteObject } from 'react-router-dom'
import { RequireCustomer } from '../../shared/auth/RouteGuards'
import { AdminMaintenancePage } from './pages/AdminMaintenancePage'
import { CheckoutPage } from './pages/CheckoutPage'

// TV1 · Giao diện / TV2 · Tính tiền, điều phối đặt hàng & bảo trì báo giá
export const checkoutRoutes: RouteObject[] = [
  {
    path: '/checkout',
    element: (
      <RequireCustomer feature="checkout">
        <CheckoutPage />
      </RequireCustomer>
    ),
  },
  {
    path: '/admin/maintenance',
    element: <AdminMaintenancePage />,
  },
]
