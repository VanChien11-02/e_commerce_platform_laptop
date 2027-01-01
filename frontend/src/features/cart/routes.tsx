import type { RouteObject } from 'react-router-dom'
import { RequireCustomer } from '../../shared/auth/RouteGuards'
import { CartPage } from './pages/CartPage'

// TV1 · Giao diện / TV2 · Các SKU trong giỏ hiện tại
export const cartRoutes: RouteObject[] = [
  {
    path: '/cart',
    element: (
      <RequireCustomer feature="cart">
        <CartPage />
      </RequireCustomer>
    ),
  },
]
