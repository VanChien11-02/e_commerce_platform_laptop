import { Link, type RouteObject } from 'react-router-dom'
import { AppLayout } from '../layouts/AppLayout'
import { Workspace } from './Workspace'
import { authRoutes } from '../features/auth/routes'
import { userRoutes } from '../features/user/routes'
import { catalogRoutes } from '../features/catalog/routes'
import { cartRoutes } from '../features/cart/routes'
import { checkoutRoutes } from '../features/checkout/routes'
import { orderRoutes } from '../features/order/routes'
import { reviewRoutes } from '../features/review/routes'
import { paymentRoutes } from '../features/payment/routes'
import { voucherRoutes } from '../features/voucher/routes'
import { inventoryRoutes } from '../features/inventory/routes'

const features = [
  ...authRoutes,
  ...userRoutes,
  ...catalogRoutes,
  ...cartRoutes,
  ...checkoutRoutes,
  ...orderRoutes,
  ...reviewRoutes,
  ...paymentRoutes,
  ...voucherRoutes,
  ...inventoryRoutes,
]

export const routes: RouteObject[] = [
  {
    element: <AppLayout />,
    children: [
      { path: '/', element: <Workspace features={features} /> },
      { path: '/admin', element: <Workspace features={features} admin /> },
      ...features,
      { path: '*', element: <Link to="/">Không tìm thấy trang. Về cửa hàng →</Link> },
    ],
  },
]
