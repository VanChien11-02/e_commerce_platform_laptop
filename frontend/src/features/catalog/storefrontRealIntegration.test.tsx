import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import { httpClient } from '../../shared/api/httpClient'
import { ToastProvider } from '../../shared/ui'
import { addCartItem } from '../cart/api'
import { HomePage } from './pages/HomePage'
import { ProductDetailPage } from './pages/ProductDetailPage'
import { catalogQueryKeys } from './viewModel'

const identity = vi.hoisted(() => ({
  user: { id: 101, role: 'CUSTOMER' as const, fullName: 'Khách A', email: 'customer-a@example.test', phone: '0901234567' } as {
    id: number
    role: 'CUSTOMER' | 'ADMIN'
    fullName: string
    email: string
    phone: string
  } | null,
}))

vi.mock('../../shared/auth/AuthContext', () => ({
  useAuth: () => ({
    user: identity.user,
    role: identity.user?.role ?? null,
    initializing: false,
  }),
}))

const ALL_REAL = 'auth,user,catalog,cart,voucher,checkout,order,review,payment,inventory'
const sampleDetail = {
  id: 1,
  brandId: 1,
  brandName: 'Dell',
  name: 'Dell A15 Gen 13',
  slug: 'dell-a15-gen13',
  description: 'Laptop học tập và lập trình',
  screen: '15.6" FHD IPS',
  weightGrams: 1400,
  active: true,
  categoryIds: [1],
  images: [{ id: 1, url: '/images/products/laptop-silver.svg', altText: 'Dell A15', position: 0 }],
  variants: [
    {
      id: 3,
      sku: 'A15-32',
      cpuId: 1,
      cpuBrand: 'Intel',
      cpuSeries: 'Core i5',
      cpuModel: '13420H',
      ramGb: 32,
      ssdGb: 512,
      gpuId: 1,
      gpuBrand: 'Intel',
      gpuModel: 'Iris Xe Graphics',
      gpuType: 'INTEGRATED' as const,
      color: 'Bạc',
      listPrice: 17900000,
      salePrice: null,
      effectivePrice: 17900000,
      warrantyMonths: 12,
      active: true,
      availableQty: 1,
    },
  ],
}

afterEach(() => {
  vi.unstubAllEnvs()
  vi.restoreAllMocks()
  identity.user = { id: 101, role: 'CUSTOMER', fullName: 'Khách A', email: 'customer-a@example.test', phone: '0901234567' }
})

function renderPage(element: React.ReactElement, path: string, routePath: string, modules: string, client = new QueryClient()) {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', modules)
  return renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <ToastProvider>
        <MemoryRouter initialEntries={[path]}>
          <Routes><Route path={routePath} element={element} /></Routes>
        </MemoryRouter>
      </ToastProvider>
    </QueryClientProvider>,
  )
}

it('hiện nút thêm trực tiếp vào giỏ thật và khối đánh giá thật trên ProductDetailPage khi bật đủ 10 module', () => {
  const client = new QueryClient()
  client.setQueryData(catalogQueryKeys.detail('dell-a15-gen13'), sampleDetail)
  client.setQueryData(catalogQueryKeys.metadata, {
    brands: [],
    categories: [{ id: 1, name: 'Lập trình' }],
    cpus: [],
    gpus: [],
    ramOptions: [32],
    ssdOptions: [512],
  })
  client.setQueryData(['reviews', 'product', 1, 0], [
    { id: 7, productId: 1, userName: 'Khách A', sku: 'A15-32', rating: 5, body: 'Máy mát và êm', createdAt: '2027-01-01T10:00:00Z' },
  ])
  client.setQueryData(['reviews', 'product', 1, 'summary', 0], { productId: 1, reviewCount: 1, averageRating: 5 })

  const html = renderPage(<ProductDetailPage />, '/products/dell-a15-gen13?sku=A15-32', '/products/:slug', ALL_REAL, client)
  expect(html).toContain('Thêm A15-32 vào giỏ hàng')
  expect(html).toContain('Đánh giá từ khách đã mua (1)')
  expect(html).toContain('Máy mát và êm')
})

it('chặn thêm vào giỏ khi lệch nguồn giữa catalog thật và cart mock', () => {
  const client = new QueryClient()
  client.setQueryData(catalogQueryKeys.detail('dell-a15-gen13'), sampleDetail)
  client.setQueryData(catalogQueryKeys.metadata, { brands: [], categories: [], cpus: [], gpus: [], ramOptions: [], ssdOptions: [] })

  const html = renderPage(<ProductDetailPage />, '/products/dell-a15-gen13?sku=A15-32', '/products/:slug', 'auth,user,catalog', client)
  expect(html).not.toContain('Thêm A15-32 vào giỏ hàng')
  expect(html).toContain('Chức năng giỏ hàng chưa được bật')
})

it('ẩn nút thêm giỏ đối với ADMIN trên trang chi tiết sản phẩm thật', () => {
  identity.user = { id: 1, role: 'ADMIN', fullName: 'Quản trị', email: 'admin@example.test', phone: '0900000000' }
  const client = new QueryClient()
  client.setQueryData(catalogQueryKeys.detail('dell-a15-gen13'), sampleDetail)
  client.setQueryData(catalogQueryKeys.metadata, { brands: [], categories: [], cpus: [], gpus: [], ramOptions: [], ssdOptions: [] })

  const html = renderPage(<ProductDetailPage />, '/products/dell-a15-gen13?sku=A15-32', '/products/:slug', ALL_REAL, client)
  expect(html).not.toContain('Thêm A15-32 vào giỏ hàng')
  expect(html).toContain('Tài khoản quản trị chỉ xem thông tin sản phẩm')
})

it('hiển thị đúng SKU thật A15-32 và mã LAP300 trên HomePage khi bật đủ 10 module thật', () => {
  const client = new QueryClient()
  client.setQueryData(['catalog', 'hero-slides'], [
    {
      sku: 'A15-32',
      slug: 'dell-a15-gen13',
      productName: 'Dell A15 Gen 13',
      description: 'Chỉ 1,4 kg, gọn nhẹ.',
      cpuModel: '13420H',
      ramGb: 32,
      ssdGb: 512,
      price: 17900000,
      stock: 1,
      screen: '15.6" FHD IPS',
      warrantyMonths: 12,
    },
  ])
  client.setQueryData(catalogQueryKeys.metadata, { brands: [], categories: [], cpus: [], gpus: [], ramOptions: [], ssdOptions: [] })
  client.setQueryData(catalogQueryKeys.products({ sort: 'price_asc' }), [])

  const html = renderPage(<HomePage />, '/', '/', ALL_REAL, client)
  expect(html).toContain('A15-32')
  expect(html).toContain('LAP300')
  expect(html).toContain('href="/products/dell-a15-gen13?sku=A15-32"')
})

it('gọi POST /cart/items với variantId thật khi gọi addCartItem ở chế độ API thật', async () => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', ALL_REAL)
  const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: {} } as never)

  await addCartItem(101, 3, 2)
  expect(post).toHaveBeenCalledWith('/cart/items', { variantId: 3, quantity: 2 })
})
