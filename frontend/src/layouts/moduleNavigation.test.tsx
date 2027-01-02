import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import { HomePage } from '../features/catalog/pages/HomePage'
import { ProductDetailPage } from '../features/catalog/pages/ProductDetailPage'
import { AdminOrdersPage } from '../features/order/pages/AdminOrdersPage'
import { OrderDetailPage } from '../features/order/pages/OrderDetailPage'
import { OrdersPage } from '../features/order/pages/OrdersPage'
import type { UserRole } from '../features/user/types'
import { mockStore } from '../shared/mock/mockStore'
import { AdminLayout } from './AdminLayout'
import { StoreLayout } from './StoreLayout'

const identity = vi.hoisted(() => ({ role: null as UserRole | null }))
vi.mock('./DemoControlBar', () => ({ DemoControlBar: () => null }))
vi.mock('../shared/auth/AuthContext', () => ({
  useAuth: () => ({
    role: identity.role,
    user: identity.role && { id: 1, role: identity.role, fullName: 'An' },
  }),
}))

afterEach(() => {
  vi.unstubAllEnvs()
  vi.restoreAllMocks()
})

function render(page: ReactElement, role: UserRole | null, modules: string, path = '/', route = '/', client = new QueryClient()) {
  identity.role = role
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', modules)
  return renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>
        <Routes><Route path={route} element={page} /></Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

it('hiển thị đúng các trang quản trị đã mở', () => {
  const html = render(<AdminLayout />, 'ADMIN', 'auth,user,order')
  expect(html).toContain('href="/admin/orders"')
  expect(html).toContain('href="/admin/users"')
  expect(html).not.toMatch(/href="\/admin(?!\/(orders|users)")/)
})

it('mở đơn ở thanh đầu trang và chân trang mà không đọc giỏ mẫu bằng ID thật', () => {
  const getCart = vi.spyOn(mockStore, 'getCart')
  const html = render(<StoreLayout />, 'CUSTOMER', 'auth,user,order')
  expect(getCart).not.toHaveBeenCalled()
  expect(html.split('</header>')[0]).toContain('href="/orders"')
  expect(html.split('<footer')[1]).toContain('href="/orders"')
  expect(html).not.toMatch(/href="\/(cart|checkout|admin)|LAP300|QR/)
})

it.each([
  ['CUSTOMER', 'auth,user'],
  [null, 'auth,user,order'],
] as const)('ẩn mọi lối tắt chưa mở cho %s với %s', (role, modules) => {
  const html = render(<StoreLayout />, role, modules)
  expect(html).not.toMatch(/href="\/(orders|cart|checkout|admin)/)
  expect(html).toContain(role ? 'href="/profile"' : 'href="/login"')
})

it('chỉ dẫn quản trị viên tới các trang quản trị đã mở từ cửa hàng', () => {
  const html = render(<StoreLayout />, 'ADMIN', 'auth,user,order')
  expect(html).toContain('href="/admin/users"')
  expect(html).toContain('href="/admin/orders"')
  expect(html).not.toMatch(/href="\/(orders|cart|checkout|admin\/payments|admin\/inventory)/)
})

it('giữ giỏ và thanh toán demo cho khách, tách riêng lối tắt quản trị', () => {
  const customer = render(<StoreLayout />, 'CUSTOMER', '')
  expect(customer).toContain('href="/cart"')
  expect(customer).toContain('href="/checkout"')
  expect(customer).not.toContain('href="/admin')
  const guest = render(<StoreLayout />, null, '')
  expect(guest).toContain('href="/cart"')
  expect(guest).not.toMatch(/href="\/(orders|admin)/)
  const admin = render(<StoreLayout />, 'ADMIN', '')
  expect(admin).toContain('href="/admin/payments"')
  expect(admin).not.toMatch(/href="\/(orders|cart|checkout)/)
})

it.each([
  [null, 'auth,user'],
  ['CUSTOMER', 'auth,user,order,checkout,voucher,payment'],
  ['ADMIN', ''],
] as const)('trang chủ chỉ giới thiệu danh mục khi %s không thể đặt hàng với %s', (role, modules) => {
  const html = render(<HomePage />, role, modules)
  expect(html).not.toMatch(/LAP300|COD|QR/)
  expect(html).toContain('chỉ xem')
  expect(html).toContain('Xem cấu hình')
})

it.each([null, 'CUSTOMER'] as const)('trang chủ giữ mã ưu đãi và giờ thanh toán cho %s ở demo', role => {
  const html = render(<HomePage />, role, '')
  expect(html).toContain('Sao chép mã LAP300')
  expect(html).toContain('COD cả ngày')
  expect(html).toContain('QR 08:00')
})

it('sản phẩm mẫu chỉ cho xem khi đã nối đơn và đánh giá thật', () => {
  const path = '/products/laptop-a15?sku=A32'
  const html = render(<ProductDetailPage />, 'CUSTOMER', 'auth,user,order,review', path, '/products/:slug')
  expect(html).toContain('SKU: A32')
  expect(html).not.toMatch(/Đánh giá từ khách|vào giỏ hàng|đặt COD/)
  expect(html).toContain('chỉ xem')
  const demo = render(<ProductDetailPage />, 'CUSTOMER', '', path, '/products/:slug')
  expect(demo).toContain('Đánh giá từ khách')
  expect(demo).toContain('Thêm A32 vào giỏ hàng')
})

it.each(['auth,user,order', 'auth,user,order,review', ''])('lọc thao tác trên từng đơn với %s', modules => {
  const client = new QueryClient()
  const { orders } = mockStore.getState()
  const delivered = orders.find(order => order.status === 'DELIVERED' && order.paymentMethod === 'COD' && order.paymentStatus === 'PAID')
  const pending = orders.find(order => order.status === 'PENDING' && order.paymentStatus === 'UNPAID')
  if (!delivered || !pending) throw new Error('Cần đơn mẫu COD đã giao và thanh toán cùng đơn chờ xác nhận chưa thanh toán.')
  const qr = { ...pending, userId: 1, paymentMethod: 'QR' }
  client.setQueryData(['orders', 'my', 1, 'ALL', 0], [delivered, qr])
  const list = render(<OrdersPage />, 'CUSTOMER', modules, '/orders', '/orders', client)
  for (const order of [delivered, qr]) {
    client.setQueryData(['orders', 'detail', order.id, 1, 0], order)
    const path = `/orders/${order.id}`
    const detail = render(<OrderDetailPage />, 'CUSTOMER', modules, path, '/orders/:id', client)
    for (const html of [list, detail]) {
      expect(html).toContain(order === qr ? 'Chưa thanh toán' : 'Đã thanh toán')
      expect(html.includes(`href="${path}/payment"`)).toBe(order === qr && modules === '')
      expect(html.includes(`href="${path}/review"`)).toBe(order === delivered && modules !== 'auth,user,order')
    }
  }
})

it('ẩn hàng đợi đối soát trên trang xử lý đơn thật, giữ lại ở demo', () => {
  expect(render(<AdminOrdersPage />, 'ADMIN', 'auth,user,order')).not.toContain('href="/admin/payments"')
  expect(render(<AdminOrdersPage />, 'ADMIN', '')).toContain('href="/admin/payments"')
})

it('trỏ link sản phẩm ở chân trang sang slug và SKU thật khi bật catalog thật, giữ link mẫu ở demo', () => {
  const realHtml = render(<StoreLayout />, null, 'auth,user,catalog')
  expect(realHtml).toContain('href="/products/dell-a15-gen13?sku=A15-32"')
  expect(realHtml).toContain('href="/products/lenovo-b14-pro?sku=B14-32"')
  expect(realHtml).toContain('href="/products/asus-studio-c16?sku=C16-16G"')
  expect(realHtml).not.toContain('href="/products/laptop-a15?sku=A32"')

  const mockHtml = render(<StoreLayout />, null, '')
  expect(mockHtml).toContain('href="/products/laptop-a15?sku=A32"')
  expect(mockHtml).toContain('href="/products/laptop-b14?sku=B32"')
  expect(mockHtml).toContain('href="/products/studio-c16-rtx?sku=C16G"')
})
