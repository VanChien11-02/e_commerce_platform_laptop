import type { RouteObject } from 'react-router-dom'
import { RequireCustomer } from '../../shared/auth/RouteGuards'
import { AdminOrdersPage } from './pages/AdminOrdersPage'
import { OrderDetailPage } from './pages/OrderDetailPage'
import { OrdersPage } from './pages/OrdersPage'

// TV1 · Giao diện / TV3 · Vòng đời đơn, giao nhận và bảo hành
export const orderRoutes: RouteObject[] = [
  {
    path: '/orders',
    element: (
      <RequireCustomer feature="orders">
        <OrdersPage />
      </RequireCustomer>
    ),
  },
  {
    path: '/orders/:id',
    element: (
      <RequireCustomer feature="orders">
        <OrderDetailPage />
      </RequireCustomer>
    ),
  },
  {
    path: '/admin/orders',
    element: <AdminOrdersPage />,
  },
]
