import type { RouteObject } from 'react-router-dom'
import { RequireCustomer } from '../../shared/auth/RouteGuards'
import { CheckoutPage } from './pages/CheckoutPage'

// TV1 · Giao diện / TV2 · Tính tiền và điều phối đặt hàng
export const checkoutRoutes: RouteObject[] = [
  {
    path: '/checkout',
    element: (
      <RequireCustomer feature="checkout">
        <CheckoutPage />
      </RequireCustomer>
    ),
  },
]
