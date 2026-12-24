import type { RouteObject } from 'react-router-dom'
import { RequireAuth } from '../../shared/auth/RouteGuards'
import { AdminOrdersPage } from './pages/AdminOrdersPage'
import { OrderDetailPage } from './pages/OrderDetailPage'
import { OrdersPage } from './pages/OrdersPage'

// TV1 · Giao diện / TV3 · Vòng đời đơn, giao nhận và bảo hành
export const orderRoutes: RouteObject[] = [
  {
    path: '/orders',
    element: (
      <RequireAuth>
        <OrdersPage />
      </RequireAuth>
    ),
  },
  {
    path: '/orders/:id',
    element: (
      <RequireAuth>
        <OrderDetailPage />
      </RequireAuth>
    ),
  },
  {
    path: '/admin/orders',
    element: <AdminOrdersPage />,
  },
]
