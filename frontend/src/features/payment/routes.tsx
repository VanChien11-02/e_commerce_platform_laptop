import type { RouteObject } from 'react-router-dom'
import { RequireAuth } from '../../shared/auth/RouteGuards'
import { AdminPaymentsPage } from './pages/AdminPaymentsPage'
import { OrderPaymentPage } from './pages/OrderPaymentPage'

// TV1 · Giao diện / TV4 · QR, đối soát và hoàn tiền
export const paymentRoutes: RouteObject[] = [
  {
    path: '/orders/:id/payment',
    element: (
      <RequireAuth>
        <OrderPaymentPage />
      </RequireAuth>
    ),
  },
  {
    path: '/admin/payments',
    element: <AdminPaymentsPage />,
  },
]
