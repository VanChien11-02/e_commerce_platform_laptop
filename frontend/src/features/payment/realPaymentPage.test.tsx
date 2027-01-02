import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import { RealOrderPaymentPage } from './pages/RealOrderPaymentPage'
import { paymentQueryKey } from './paymentModel'

vi.mock('../../shared/auth/AuthContext', () => ({
  useAuth: () => ({
    user: { id: 101, role: 'CUSTOMER', fullName: 'Khách A' },
  }),
}))

afterEach(() => {
  vi.unstubAllEnvs()
  vi.restoreAllMocks()
})

it('hiển thị nội dung chuyển khoản (content) trong danh sách giao dịch đã đối chiếu phía khách hàng', () => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,order,payment')

  const client = new QueryClient()
  client.setQueryData(paymentQueryKey(101, 42), {
    orderId: 42,
    orderCode: 'DH42',
    status: 'CONFIRMED',
    paymentMethod: 'QR',
    paymentStatus: 'PAID',
    totalDue: 17600000,
    transferCode: 'LAPTOP DH42',
    serverNow: '2027-01-02T03:00:00Z',
    payBy: '2027-01-02T03:15:00Z',
    holdUntil: '2027-01-02T03:30:00Z',
    reportedAt: '2027-01-02T02:55:00Z',
    qrVisible: false,
    canReport: false,
    canCancelUnpaid: false,
    requestStartedAt: 0,
    bankInfo: {
      bankName: 'Vietcombank',
      accountNumber: '0011223344',
      receivingAccount: '0011223344',
      accountHolder: 'LAPTOP STORE',
      supportPhone: '1900 1234',
    },
    money: {
      totalDue: 17600000,
      received: 17600000,
      refundPending: 0,
      refunded: 0,
      collectOnDelivery: 0,
    },
    items: [
      { id: 1, variantId: 3, sku: 'A15-32', productName: 'Dell A15 Gen 13', quantity: 1, unitPrice: 17900000, lineTotal: 17900000 },
    ],
    matchedTransactions: [
      {
        id: 99,
        bankReference: 'FT270102999',
        amount: 17600000,
        content: 'CK LAPTOP DH42 KHACH A',
        creditedAt: '2027-01-02T02:58:00Z',
        status: 'VERIFIED',
        verifiedAt: '2027-01-02T02:59:00Z',
        refundStatus: 'NONE',
        refundAmount: 0,
        refundReference: null,
        refundedAt: null,
        note: 'Đủ tiền',
      },
    ],
  })

  const html = renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={['/orders/42/payment']}>
        <Routes><Route path="/orders/:id/payment" element={<RealOrderPaymentPage />} /></Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )

  expect(html).toContain('FT270102999')
  expect(html).toContain('Nội dung: CK LAPTOP DH42 KHACH A')
})

it('hiển thị ảnh mã VietQR NAPAS 247 và nút sao chép chuỗi EMVCo khi đang chờ chuyển khoản', () => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,order,payment')

  const client = new QueryClient({
    defaultOptions: { queries: { staleTime: 60_000 } },
  })
  client.setQueryData(paymentQueryKey(101, 43), {
    orderId: 43,
    orderCode: 'DH43',
    status: 'PENDING',
    paymentMethod: 'QR',
    paymentStatus: 'UNPAID',
    totalDue: 17600000,
    transferCode: 'LAPTOP43',
    serverNow: '2027-01-02T03:00:00Z',
    payBy: '2027-01-02T03:15:00Z',
    holdUntil: '2027-01-02T03:30:00Z',
    reportedAt: null,
    qrVisible: true,
    canReport: true,
    canCancelUnpaid: true,
    requestStartedAt: performance.now(),
    bankInfo: {
      bankName: 'Vietcombank (VCB)',
      accountNumber: '1029384756',
      receivingAccount: 'VCB-1029384756',
      accountHolder: 'CONG TY LAPTOP STORE',
      supportPhone: '1900 1234',
      vietqrBankBin: '970436',
      vietqrTemplate: 'compact2',
      vietqrImageUrl: 'https://img.vietqr.io/image/970436-1029384756-compact2.png?amount=17600000&addInfo=LAPTOP43',
      vietqrPayload: '00020101021238540010A00000072701240006970436011010293847560208QRIBFTTA53037045408176000005802VN62120808LAPTOP436304ABCD',
    },
    money: {
      totalDue: 17600000,
      received: 0,
      refundPending: 0,
      refunded: 0,
      collectOnDelivery: 0,
    },
    items: [
      { id: 2, variantId: 3, sku: 'A15-32', productName: 'Dell A15 Gen 13', quantity: 1, unitPrice: 17900000, lineTotal: 17900000 },
    ],
    matchedTransactions: [],
  })

  const html = renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={['/orders/43/payment']}>
        <Routes><Route path="/orders/:id/payment" element={<RealOrderPaymentPage />} /></Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )

  expect(html).toContain('VietQR · NAPAS 247')
  expect(html).toContain('BIN 970436')
  expect(html).toContain('https://img.vietqr.io/image/970436-1029384756-compact2.png')
  expect(html).toContain('Sao chép chuỗi VietQR')
  expect(html).toContain('Mở / Tải mã QR')
})
