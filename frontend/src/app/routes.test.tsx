import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter, Outlet, useRoutes } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import type { UserRole } from '../features/user/types'
import { routes } from './routes'

const identity = vi.hoisted(() => ({ role: null as UserRole | null, initializing: false }))
vi.mock('../shared/auth/AuthContext', () => ({ useAuth: () => identity }))
vi.mock('../layouts/StoreLayout', () => ({ StoreLayout: () => <Outlet /> }))
vi.mock('../layouts/AdminLayout', () => ({ AdminLayout: () => <Outlet /> }))
// SSR không chạy hiệu ứng của Navigate. Kiểm tra đích do guard yêu cầu.
vi.mock('react-router-dom', async importOriginal => ({
  ...await importOriginal<typeof import('react-router-dom')>(),
  Navigate: ({ to }: { to: string }) => <span>{to}</span>,
}))
vi.mock('../features/order/pages/OrdersPage', () => ({ OrdersPage: () => 'ORDER_LIST' }))
vi.mock('../features/order/pages/OrderDetailPage', () => ({ OrderDetailPage: () => 'ORDER_DETAIL' }))
vi.mock('../features/review/pages/ReviewPage', () => ({ ReviewPage: () => 'REVIEW' }))
vi.mock('../features/review/pages/AdminReviewsPage', () => ({ AdminReviewsPage: () => 'ADMIN_REVIEWS' }))
vi.mock('../features/checkout/pages/AdminMaintenancePage', () => ({ AdminMaintenancePage: () => 'ADMIN_MAINTENANCE' }))
vi.mock('../features/payment/pages/OrderPaymentPage', () => ({ OrderPaymentPage: () => 'PAYMENT' }))
vi.mock('../features/cart/pages/CartPage', () => ({ CartPage: () => 'CART' }))
vi.mock('../features/checkout/pages/CheckoutPage', () => ({ CheckoutPage: () => 'CHECKOUT' }))
vi.mock('../features/user/pages/ProfilePage', () => ({ ProfilePage: () => 'PROFILE' }))
vi.mock('./AdminDashboardPage', () => ({ AdminDashboardPage: () => 'DASHBOARD' }))
vi.mock('../features/user/pages/AdminUsersPage', () => ({ AdminUsersPage: () => 'ADMIN_USERS' }))
vi.mock('../features/order/pages/AdminOrdersPage', () => ({ AdminOrdersPage: () => 'ADMIN_ORDERS' }))
vi.mock('../features/payment/pages/AdminPaymentsPage', () => ({ AdminPaymentsPage: () => 'ADMIN_PAYMENTS' }))
vi.mock('../features/catalog/pages/AdminProductsPage', () => ({ AdminProductsPage: () => 'ADMIN_PRODUCTS' }))
vi.mock('../features/inventory/pages/AdminInventoryPage', () => ({ AdminInventoryPage: () => 'INVENTORY' }))
vi.mock('../features/inventory/pages/AdminSuppliersPage', () => ({ AdminSuppliersPage: () => 'SUPPLIERS' }))
vi.mock('../features/voucher/pages/AdminVouchersPage', () => ({ AdminVouchersPage: () => 'VOUCHERS' }))

function Tree() {
  return useRoutes(routes)
}

function visit(path: string, role: UserRole | null, modules = 'auth,user') {
  identity.role = role
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', modules)
  return renderToStaticMarkup(<MemoryRouter initialEntries={[path]}><Tree /></MemoryRouter>)
}

afterEach(() => {
  vi.unstubAllEnvs()
  identity.initializing = false
})

function expectUnavailable(html: string, page: string) {
  expect(html).toContain('Chức năng chưa khả dụng')
  expect(html).toContain('href="/"')
  expect(html).not.toContain(page)
  expect(html).not.toContain('/admin/users')
}

it.each([
  ['/orders', 'CUSTOMER', 'ORDER_LIST'],
  ['/orders/42', 'CUSTOMER', 'ORDER_DETAIL'],
  ['/admin/orders', 'ADMIN', 'ADMIN_ORDERS'],
] as const)('mở %s theo module order sau khi xét vai trò', (path, role, page) => {
  const wrongRole = role === 'ADMIN' ? 'CUSTOMER' : 'ADMIN'
  expect(visit(path, wrongRole)).toContain('403')
  expect(visit(path, wrongRole, 'auth,user,order')).toContain('403')
  expectUnavailable(visit(path, role), page)
  expect(visit(path, role, 'auth,user,order')).toBe(page)
  expect(visit(path, role, '')).toBe(page)
})

it('chỉ cho phép đánh giá khi có cả order và review hoặc đang demo', () => {
  const path = '/orders/42/review'
  expectUnavailable(visit(path, 'CUSTOMER', 'order'), 'REVIEW')
  expectUnavailable(visit(path, 'CUSTOMER', 'review'), 'REVIEW')
  expect(visit(path, 'CUSTOMER', 'order,review')).toBe('REVIEW')
  expect(visit(path, 'CUSTOMER', '')).toBe('REVIEW')
})

it.each([
  ['/admin/products', 'ADMIN_PRODUCTS'],
  ['/admin/inventory', 'INVENTORY'],
  ['/admin/suppliers', 'SUPPLIERS'],
] as const)('mở %s khi bật cả catalog và inventory sau khi xét vai trò', (path, page) => {
  expect(visit(path, 'CUSTOMER', 'auth,user,catalog,inventory')).toContain('403')
  expectUnavailable(visit(path, 'ADMIN', 'auth,user,catalog'), page)
  expectUnavailable(visit(path, 'ADMIN', 'auth,user,inventory'), page)
  expect(visit(path, 'ADMIN', 'auth,user,catalog,inventory')).toBe(page)
  expect(visit(path, 'ADMIN', '')).toBe(page)
})

it.each([
  ['/orders/42/payment', 'CUSTOMER', 'PAYMENT', 'order,payment'],
  ['/cart', 'CUSTOMER', 'CART', 'cart'],
  ['/checkout', 'CUSTOMER', 'CHECKOUT', 'cart,voucher,checkout,order'],
  ['/admin/payments', 'ADMIN', 'ADMIN_PAYMENTS', 'order,payment'],
  ['/admin/vouchers', 'ADMIN', 'VOUCHERS', 'voucher'],
  ['/admin/reviews', 'ADMIN', 'ADMIN_REVIEWS', 'review'],
  ['/admin/maintenance', 'ADMIN', 'ADMIN_MAINTENANCE', 'checkout'],
] as const)('mở %s khi đủ API thật và đúng vai trò', (path, role, page, modules) => {
  expectUnavailable(visit(path, role, 'auth,user,order'), page)
  expect(visit(path, role, 'order,review,payment,cart,checkout,catalog,inventory,voucher')).toBe(page)
  expect(visit(path,role,modules)).toBe(page)
  expect(visit(path,role==='ADMIN'?'CUSTOMER':'ADMIN',modules)).toContain('403')
  expect(visit(path, role, '')).toBe(page)
})

it('mở trang gốc quản trị khi đủ order, inventory, payment và chuyển hướng sang người dùng khi thiếu', () => {
  expect(visit('/admin', 'ADMIN')).toContain('/admin/users')
  expect(visit('/admin', 'ADMIN', 'order,inventory')).toContain('/admin/users')
  expect(visit('/admin', 'ADMIN', 'order,inventory,payment')).toBe('DASHBOARD')
  expect(visit('/admin/users', 'ADMIN')).toBe('ADMIN_USERS')
  expect(visit('/admin', 'ADMIN', '')).toBe('DASHBOARD')
  expect(visit('/admin/users', 'ADMIN', '')).toBe('ADMIN_USERS')
})

it('chặn URL quản trị chưa khai báo kể cả ở demo', () => {
  expect(visit('/admin/unknown', 'CUSTOMER')).toContain('403')
  expectUnavailable(visit('/admin/unknown', 'ADMIN'), 'DASHBOARD')
  expectUnavailable(visit('/admin/unknown', 'ADMIN', ''), 'DASHBOARD')
})

it('đợi khôi phục phiên rồi giữ cả query khi chuyển khách về đăng nhập', () => {
  identity.initializing = true
  expect(visit('/orders', null)).toContain('Đang kiểm tra phiên')
  identity.initializing = false
  expect(visit('/orders/42?tab=items', null)).toContain('/login?redirect=%2Forders%2F42%3Ftab%3Ditems')
  expect(visit('/admin/orders', null)).toContain('/login?redirect=%2Fadmin%2Forders')
})

it('giữ quyền truy cập hồ sơ cho cả hai vai trò', () => {
  expect(visit('/profile', 'CUSTOMER')).toBe('PROFILE')
  expect(visit('/profile', 'ADMIN')).toBe('PROFILE')
})
