import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import { httpClient } from '../../shared/api/httpClient'
import { ToastProvider } from '../../shared/ui'
import { fetchAdminReviews, updateReviewVisibilityAction } from './api'
import { AdminReviewsPage } from './pages/AdminReviewsPage'

afterEach(() => {
  vi.unstubAllEnvs()
  vi.restoreAllMocks()
})

it('gọi API thật để liệt kê và cập nhật trạng thái hiển thị đánh giá', async () => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,review')
  const get = vi.spyOn(httpClient, 'get').mockResolvedValue({ data: [] } as never)
  const patch = vi.spyOn(httpClient, 'patch').mockResolvedValue({ data: { id: 5, visible: false } } as never)

  await fetchAdminReviews({ visible: true })
  expect(get).toHaveBeenCalledWith('/admin/reviews', { params: { visible: true } })

  const updated = await updateReviewVisibilityAction(5, false)
  expect(patch).toHaveBeenCalledWith('/admin/reviews/5/visibility', { visible: false })
  expect(updated.visible).toBe(false)
})

it('hiển thị danh sách đánh giá và nút Ẩn / Hiện trên AdminReviewsPage', () => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,review')

  const client = new QueryClient()
  client.setQueryData(['admin', 'reviews', 'ALL', 'real'], [
    {
      id: 11,
      orderId: 2,
      orderItemId: 4,
      productId: 1,
      userId: 5,
      userName: 'Khách A',
      sku: 'A15-32',
      rating: 5,
      body: 'Đánh giá hợp lệ',
      visible: true,
      createdAt: '2027-01-02T03:00:00Z',
    },
    {
      id: 12,
      orderId: 3,
      orderItemId: 6,
      productId: 1,
      userId: 6,
      userName: 'Khách B',
      sku: 'A15-16',
      rating: 1,
      body: 'Nội dung spam đã ẩn',
      visible: false,
      createdAt: '2027-01-02T04:00:00Z',
    },
  ])

  const html = renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <ToastProvider>
        <MemoryRouter>
          <AdminReviewsPage />
        </MemoryRouter>
      </ToastProvider>
    </QueryClientProvider>,
  )

  expect(html).toContain('Quản lý đánh giá sản phẩm')
  expect(html).toContain('Đánh giá hợp lệ')
  expect(html).toContain('Ẩn đánh giá')
  expect(html).toContain('Nội dung spam đã ẩn')
  expect(html).toContain('Hiện lại')
})
