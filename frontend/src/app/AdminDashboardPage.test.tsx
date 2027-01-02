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

it('hiển thị biểu đồ doanh thu, hiệu quả voucher LAP300, biên lợi nhuận gộp và nút xuất CSV', () => {
  const client = new QueryClient()
  client.setQueryData(['admin', 'dashboard', 'orders', 'real'], [
    {
      id: 10,
      orderCode: 'DH-LAP300-01',
      paymentMethod: 'COD',
      status: 'DELIVERED',
      paymentStatus: 'PAID',
      recipientName: 'Khách A',
      voucherCode: 'LAP300',
      subtotal: 17_900_000,
      discountAmount: 300_000,
      shippingFee: 0,
      totalDue: 17_600_000,
      createdAt: '2027-01-01T04:00:00Z',
      deliveredAt: '2027-01-02T04:00:00Z',
      items: [{ id: 1, sku: 'A15-32', quantity: 1 }],
    },
  ])
  client.setQueryData(['admin', 'dashboard', 'inventory', 'real'], [])
  client.setQueryData(['admin', 'dashboard', 'transactions', 'real'], [])
  client.setQueryData(['admin', 'dashboard', 'import-movements', 'real'], [
    { id: 1, variantId: 2, sku: 'A15-32', kind: 'IMPORT', delta: 2, unitCost: 16_800_000 },
  ])
  client.setQueryData(['admin', 'dashboard', 'vouchers', 'real'], [
    {
      id: 1,
      code: 'LAP300',
      discountType: 'FIXED',
      discountValue: 300_000,
      usageCount: 15,
      usageLimit: 100,
      active: true,
    },
  ])

  const html = renderDashboard(client)
  expect(html).toContain('Biểu đồ &amp; phân tích hiệu quả kinh doanh')
  expect(html).toContain('Xuất CSV')
  expect(html).toContain('15/100 lượt (15%)')
  expect(html).toContain('800.000')
  expect(html).toContain('Biên lãi: 4.5%')
  expect(html).toContain('aria-label="Biểu đồ doanh thu thuần và số đơn hàng theo ngày"')
})
