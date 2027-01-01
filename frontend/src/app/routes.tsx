import { Link, Navigate, type RouteObject } from 'react-router-dom'
import { AdminLayout } from '../layouts/AdminLayout'
import { StoreLayout } from '../layouts/StoreLayout'
import { isModuleMockEnabled } from '../shared/api/featureFlags'
import { RequireAdmin } from '../shared/auth/RouteGuards'
import { HomePage } from '../features/catalog/pages/HomePage'
import { authRoutes } from '../features/auth/routes'
import { userRoutes } from '../features/user/routes'
import { catalogRoutes } from '../features/catalog/routes'
import { cartRoutes } from '../features/cart/routes'
import { checkoutRoutes } from '../features/checkout/routes'
import { orderRoutes } from '../features/order/routes'
import { reviewRoutes } from '../features/review/routes'
import { paymentRoutes } from '../features/payment/routes'
import { voucherRoutes } from '../features/voucher/routes'
import { canOpenVoucherAdmin } from '../features/voucher/adminVoucherAccess'
import { canOpenOrderAdmin } from '../features/order/adminOrderAccess'
import { inventoryRoutes } from '../features/inventory/routes'
import { AdminDashboardPage } from './AdminDashboardPage'

const allFeatureRoutes: RouteObject[] = [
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

const storeFeatureRoutes = allFeatureRoutes.filter(r => !r.path?.startsWith('/admin'))
const adminFeatureRoutes = allFeatureRoutes.filter(r => r.path?.startsWith('/admin'))

export const routes: RouteObject[] = [
  {
    element: <StoreLayout />,
    children: [
      { path: '/', element: <HomePage /> },
      ...storeFeatureRoutes,
      {
        path: '*',
        element: (
          <div className="container-app py-16 text-center">
            <h1 className="text-2xl font-extrabold text-slate-900">Không tìm thấy trang</h1>
            <p className="mt-2 text-sm text-slate-600">Đường dẫn bạn truy cập không tồn tại.</p>
            <Link
              to="/"
              className="mt-5 inline-block rounded-xl bg-blue-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-blue-700"
            >
              Về cửa hàng →
            </Link>
          </div>
        ),
      },
    ],
  },
  {
    element: (
      <RequireAdmin>
        <AdminLayout />
      </RequireAdmin>
    ),
    children: [
      { path: '/admin', element: isModuleMockEnabled('auth') ? <AdminDashboardPage /> : <Navigate to="/admin/users" replace /> },
      ...adminFeatureRoutes.map(route => (route.path === '/admin/vouchers'
        ? canOpenVoucherAdmin()
        : route.path === '/admin/orders' ? canOpenOrderAdmin()
        : isModuleMockEnabled('auth') || route.path === '/admin/users')
        ? route
        : { ...route, element: <Navigate to="/admin/users" replace /> }),
    ],
  },
]
