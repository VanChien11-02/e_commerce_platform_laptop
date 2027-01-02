import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, expect, it, vi } from 'vitest'
import { httpClient } from '../../shared/api/httpClient'
import { subscribeNewsletter } from '../../shared/api/newsletterApi'
import { ToastProvider } from '../../shared/ui'
import { runQuoteCleanup } from './maintenanceApi'
import { AdminMaintenancePage } from './pages/AdminMaintenancePage'

afterEach(() => {
  vi.unstubAllEnvs()
  vi.restoreAllMocks()
})

it('gọi API dọn quote quá hạn và đăng ký nhận ưu đãi thật', async () => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,checkout')
  const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: { dryRun: true, deleted: 0 } } as never)

  await runQuoteCleanup(true)
  expect(post).toHaveBeenCalledWith('/admin/checkout/quotes/cleanup', { dryRun: true })

  await subscribeNewsletter('  user@example.test ')
  expect(post).toHaveBeenCalledWith('/newsletter/subscriptions', { email: 'user@example.test' })
})

it('hiển thị thông số bảo trì quote, trạng thái dịch vụ ngoài và danh sách email đăng ký ưu đãi', () => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,checkout')

  const client = new QueryClient()
  client.setQueryData(['admin', 'checkout', 'maintenance'], {
    cleanup: { enabled: true, retentionHours: 24, batchSize: 200, fixedDelayMs: 3600000 },
    asOf: '2027-01-02T05:00:00Z',
    cutoff: '2027-01-01T05:00:00Z',
    eligible: 3,
    lastRun: null,
    policyVersion: 'sample-2027-01-v1',
    tariffs: {
      pickupEtaLabel: 'Sau khi cửa hàng xác nhận sẵn sàng',
      standard: { baseFee: 20000, includedMeters: 5000, extraPerKm: 3000, maxMeters: 50000, etaLabel: '1–2 ngày' },
      express: { baseFee: 35000, includedMeters: 3000, extraPerKm: 5000, maxMeters: 20000, etaLabel: '2–4 giờ' },
    },
  })
  client.setQueryData(['admin', 'system', 'integrations'], {
    delivery: { provider: 'FIXTURE', originAddress: '227 Nguyễn Văn Cừ, TP.HCM', policyVersion: 'sample-2027-01-v1', googleConfigured: false },
    mail: { enabled: false, host: 'smtp.gmail.com', port: 587, fromName: 'LaptopStore', credentialsConfigured: false, otpKeyConfigured: false },
    payment: {
      bankName: 'Vietcombank (VCB)',
      accountNumber: '1029384756',
      receivingAccount: 'VCB-1029384756',
      accountHolder: 'CONG TY LAPTOP STORE DEMO',
      supportPhone: '1900 1234',
      schedulerEnabled: true,
      vietqrBankBin: '',
      qrWindow: '08:00–20:30 (Asia/Ho_Chi_Minh)',
    },
    ai: {
      enabled: true,
      model: 'gemini-2.5-flash',
      geminiConfigured: true,
      zaloConfigured: true,
      zaloDisplayName: 'Tư vấn viên LaptopStore',
    },
  })
  client.setQueryData(['admin', 'newsletter', 'subscriptions'], [
    { id: 1, email: 'khach.uu.dai@example.test', subscribedAt: '2027-01-02T05:00:00Z', alreadySubscribed: false },
  ])

  const html = renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <ToastProvider>
        <MemoryRouter>
          <AdminMaintenancePage />
        </MemoryRouter>
      </ToastProvider>
    </QueryClientProvider>,
  )

  expect(html).toContain('Bảo trì báo giá giao hàng')
  expect(html).toContain('sample-2027-01-v1')
  expect(html).toContain('FIXTURE')
  expect(html).toContain('Trợ lý AI (Gemini + Zalo)')
  expect(html).toContain('gemini-2.5-flash')
  expect(html).toContain('Gemini Live')
  expect(html).toContain('khach.uu.dai@example.test')
})
