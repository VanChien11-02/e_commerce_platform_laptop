import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import { AdminDashboardPage } from './AdminDashboardPage'

const ALL_REAL = 'auth,user,catalog,cart,voucher,checkout,order,review,payment,inventory'

afterEach(() => {
  vi.unstubAllEnvs()
  vi.restoreAllMocks()
})

function renderDashboard(client: QueryClient, modules = ALL_REAL) {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', modules)
  return renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <AdminDashboardPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

it('tổng hợp KPI vận hành thật từ 3 nguồn admin mà không cộng trùng doanh thu COD và QR', () => {
  const client = new QueryClient()
  client.setQueryData(['admin', 'dashboard', 'orders', 'real'], [
    {
      id: 1,
      orderCode: 'DH-QR-01',
      paymentMethod: 'QR',
      status: 'PENDING',
      paymentStatus: 'PENDING_VERIFICATION',
      recipientName: 'Khách A',
      totalDue: 17600000,
      items: [{ id: 1, sku: 'A15-32', quantity: 1 }],
    },
    {
      id: 2,
      orderCode: 'DH-COD-01',
      paymentMethod: 'COD',
      status: 'PENDING',
      paymentStatus: 'UNPAID',
      recipientName: 'Khách B',
      totalDue: 16900000,
      items: [{ id: 2, sku: 'A15-16', quantity: 1 }],
    },
    {
      id: 3,
      orderCode: 'DH-COD-DONE',
      paymentMethod: 'COD',
      status: 'DELIVERED',
      paymentStatus: 'PAID',
      recipientName: 'Khách A',
      totalDue: 15000000,
      items: [{ id: 3, sku: 'B14-32', quantity: 1 }],
    },
    {
      id: 4,
      orderCode: 'DH-QR-DONE',
      paymentMethod: 'QR',
      status: 'DELIVERED',
      paymentStatus: 'PAID',
      recipientName: 'Khách B',
      totalDue: 20000000,
      items: [{ id: 4, sku: 'C16-16G', quantity: 1 }],
    },
  ])
  client.setQueryData(['admin', 'dashboard', 'inventory', 'real'], [
    { variantId: 1, sku: 'A15-8', onHand: 0, temporaryQty: 0, confirmedQty: 0, availableQty: 0 },
    { variantId: 2, sku: 'A15-32', onHand: 2, temporaryQty: 1, confirmedQty: 0, availableQty: 1 },
    { variantId: 3, sku: 'B14-32', onHand: 5, temporaryQty: 0, confirmedQty: 0, availableQty: 5 },
  ])
  client.setQueryData(['admin', 'dashboard', 'transactions', 'real'], [
    { id: 10, status: 'VERIFIED', amount: 20500000, refundStatus: 'REFUNDED', refundAmount: 500000 },
    { id: 11, status: 'UNMATCHED', amount: 9000000, refundStatus: 'NONE', refundAmount: 0 },
  ])

  const html = renderDashboard(client)
  // COD delivered = 15.000.000, QR verified net = 20.500.000 - 500.000 = 20.000.000 -> tổng 35.000.000
  expect(html).toContain('35.000.000')
  expect(html).toContain('COD đã giao: 15.000.000 đ · QR: 20.000.000 đ')
  expect(html).toContain('DH-QR-01')
  expect(html).toContain('DH-COD-01')
  expect(html).not.toContain('DH-COD-DONE')
  expect(html).toContain('A15-8')
  expect(html).toContain('A15-32')
  expect(html).not.toContain('B14-32')
})

it('hiển thị trạng thái đang tải khi chưa có dữ liệu API thật', () => {
  const html = renderDashboard(new QueryClient())
  expect(html).toContain('Đang tải số liệu vận hành')
})
