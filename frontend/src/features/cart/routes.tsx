import type { RouteObject } from 'react-router-dom'
import { RequireAuth } from '../../shared/auth/RouteGuards'
import { CartPage } from './pages/CartPage'

// TV1 · Giao diện / TV2 · Các SKU trong giỏ hiện tại
export const cartRoutes: RouteObject[] = [
  {
    path: '/cart',
    element: (
      <RequireAuth>
        <CartPage />
      </RequireAuth>
    ),
  },
]
