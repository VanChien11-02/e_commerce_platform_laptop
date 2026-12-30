import type { RouteObject } from 'react-router-dom'
import { RequireCustomer } from '../../shared/auth/RouteGuards'
import { AdminPaymentsPage } from './pages/AdminPaymentsPage'
import { OrderPaymentPage } from './pages/OrderPaymentPage'

// TV1 · Giao diện / TV4 · QR, đối soát và hoàn tiền
export const paymentRoutes: RouteObject[] = [
  {
    path: '/orders/:id/payment',
    element: (
      <RequireCustomer feature="payment">
        <OrderPaymentPage />
      </RequireCustomer>
    ),
  },
  {
    path: '/admin/payments',
    element: <AdminPaymentsPage />,
  },
]
