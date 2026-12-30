import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import axios, { type AxiosRequestConfig } from 'axios'
import { afterEach, expect, it, vi } from 'vitest'
import { httpClient } from '../../shared/api/httpClient'
import { BrowserSession } from '../../shared/auth/session'
import { mockStore } from '../../shared/mock/mockStore'
import { setSimulatedClock } from '../../shared/utils/vnClock'
import {
  fetchAdminBankTransactions,
  fetchAdminQrOrders,
  fetchOrderPaymentDetail,
  recordBankTransactionAction,
  reportQrTransferAction,
  runExpireOverdueQrAction,
  updateBankRefundAction,
  verifyQrOrderAction,
} from './api'

afterEach(() => {
  vi.unstubAllEnvs()
  vi.restoreAllMocks()
  setSimulatedClock('10:00')
})

it('routes all 8 customer and admin payment endpoints accurately in real API mode', async () => {
  vi.stubEnv('VITE_REAL_MODULES', 'payment')
  const get = vi.spyOn(httpClient, 'get').mockResolvedValue({ data: [] } as never)
  const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: { expiredCount: 1, expiredOrderIds: [42] } } as never)
  const patch = vi.spyOn(httpClient, 'patch').mockResolvedValue({ data: {} } as never)

  await fetchOrderPaymentDetail(42, 1)
  await reportQrTransferAction(42, 1)
  await fetchAdminQrOrders()
  await fetchAdminQrOrders({ status: 'PENDING', paymentStatus: 'PENDING_VERIFICATION' })
  await fetchAdminBankTransactions()
  await fetchAdminBankTransactions({
    status: 'UNMATCHED',
    refundStatus: 'PENDING',
    orderId: 42,
    keyword: '  BANK01  ',
  })
  await fetchAdminBankTransactions({ keyword: '   ' })
  await recordBankTransactionAction(3, {
    receivingAccount: 'VCB-1029384756',
    bankReference: 'BANK01',
    amount: 17_600_000,
    creditedAt: '2026-12-30T03:00:00.000Z',
    content: 'LT1042',
    note: '  Bảng kê mẫu  ',
  })
  await verifyQrOrderAction(42, [10, 11], 3)
  await updateBankRefundAction(10, 3, {
    status: 'PENDING',
    refundAmount: 100_000,
    refundReference: '   ',
    note: 'Hoàn tiền thừa',
  })
  await updateBankRefundAction(10, 3, {
    status: 'REFUNDED',
    refundAmount: 100_000,
    refundReference: 'RF-1042',
    note: 'Đã hoàn',
  })
  const expireResult = await runExpireOverdueQrAction()

  expect(get).toHaveBeenNthCalledWith(1, '/orders/42/payment')
  expect(get).toHaveBeenNthCalledWith(2, '/admin/payments/orders', { params: undefined })
  expect(get).toHaveBeenNthCalledWith(3, '/admin/payments/orders', {
    params: { status: 'PENDING', paymentStatus: 'PENDING_VERIFICATION' },
  })
  expect(get).toHaveBeenNthCalledWith(4, '/admin/payments/transactions', { params: undefined })
  expect(get).toHaveBeenNthCalledWith(5, '/admin/payments/transactions', {
    params: { status: 'UNMATCHED', refundStatus: 'PENDING', orderId: 42, keyword: 'BANK01' },
  })
  expect(get).toHaveBeenNthCalledWith(6, '/admin/payments/transactions', { params: undefined })

  expect(post).toHaveBeenNthCalledWith(1, '/orders/42/payment/report')
  expect(post).toHaveBeenNthCalledWith(2, '/admin/payments/transactions', {
    receivingAccount: 'VCB-1029384756',
    bankReference: 'BANK01',
    amount: 17_600_000,
    creditedAt: '2026-12-30T03:00:00.000Z',
    content: 'LT1042',
    note: 'Bảng kê mẫu',
  })
  expect(post).toHaveBeenNthCalledWith(3, '/admin/payments/orders/42/verify', { transactionIds: [10, 11] })
  expect(post).toHaveBeenNthCalledWith(4, '/admin/payments/expire-overdue')
  expect(expireResult).toEqual({ expiredCount: 1, expiredOrderIds: [42] })

  expect(patch).toHaveBeenNthCalledWith(1, '/admin/payments/transactions/10/refund', {
    status: 'PENDING',
    refundAmount: 100_000,
    note: 'Hoàn tiền thừa',
  })
  expect(patch).toHaveBeenNthCalledWith(2, '/admin/payments/transactions/10/refund', {
    status: 'REFUNDED',
    refundAmount: 100_000,
    refundReference: 'RF-1042',
    note: 'Đã hoàn',
  })
})

it('bootstraps CSRF before admin payment verify POST and attaches Bearer JWT via BrowserSession', async () => {
  const calls: Array<{ method?: string; url?: string; auth?: unknown }> = []
  const api = axios.create({ baseURL: '/api/v1' })
  api.request = vi.fn(async (config: AxiosRequestConfig) => {
    calls.push({ method: config.method, url: config.url, auth: config.headers?.Authorization })
    if (config.url === '/auth/login') {
      return {
        data: {
          accessToken: 'admin-jwt-token',
          user: {
            id: 3,
            email: 'admin@demo.vn',
            fullName: 'Admin',
            phone: null,
            address: null,
            role: 'ADMIN',
            createdAt: '2026-12-30T00:00:00Z',
          },
        },
      }
    }
    return { data: {} }
  }) as typeof api.request

  const testSession = new BrowserSession(api)
  await testSession.signIn('login', { email: 'admin@demo.vn', password: 'secret' })
  await testSession.request({ method: 'post', url: '/admin/payments/orders/42/verify', data: { transactionIds: [1] } })

  expect(calls[0]).toEqual({ method: undefined, url: '/health', auth: undefined })
  expect(calls[1]).toEqual({ method: 'post', url: '/auth/login', auth: undefined })
  expect(calls[2]).toEqual({
    method: 'post',
    url: '/admin/payments/orders/42/verify',
    auth: 'Bearer admin-jwt-token',
  })
})

it('preserves full mockStore parity for QR payment detail, report, verify outcomes, refund, and expiry in mock mode', async () => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', '')
  setSimulatedClock('10:00')
  mockStore.reset()

  const users = mockStore.getState().users
  const customers = users.filter(u => u.role === 'CUSTOMER')
  const admin = users.find(u => u.role === 'ADMIN')!
  const customerA = customers[0]
  const customerB = customers[1]
  expect(customerA && customerB && admin).toBeTruthy()

  // Customer B places QR order for A32 with LAP300 -> 17_600_000
  const a32 = mockStore.getState().variants.find(v => v.sku === 'A32')
  expect(a32).toBeDefined()
  mockStore.addToCart(customerB.id, a32!.id, 1)
  const order = mockStore.placeOrder({
    userId: customerB.id,
    recipientName: customerB.fullName,
    recipientPhone: customerB.phone,
    shippingAddress: customerB.address || 'TP.HCM',
    paymentMethod: 'QR',
    voucherCode: 'LAP300',
    requestKey: 'req-payment-api-test-1',
  })

  const detail = await fetchOrderPaymentDetail(order.id, customerB.id)
  expect(detail.orderId).toBe(order.id)
  expect(detail.qrVisible).toBe(true)
  expect(detail.canReport).toBe(true)
  expect(detail.canCancelUnpaid).toBe(true)
  expect(detail.bankInfo.accountNumber).toBeTruthy()
  expect(detail.money.totalDue).toBe(17_600_000)

  // Customer A cannot read Customer B's QR payment detail
  await expect(fetchOrderPaymentDetail(order.id, customerA.id)).rejects.toThrow()

  // First report succeeds, second report is idempotent without changing holdUntil
  const reported1 = await reportQrTransferAction(order.id, customerB.id)
  expect(reported1.alreadyReported).toBe(false)
  expect(reported1.paymentStatus).toBe('PENDING_VERIFICATION')
  const reported2 = await reportQrTransferAction(order.id, customerB.id)
  expect(reported2.alreadyReported).toBe(true)
  expect(reported2.holdUntil).toBe(reported1.holdUntil)

  // Admin queue lists the order
  const queue = await fetchAdminQrOrders({ status: 'PENDING' })
  expect(queue.some(item => item.orderId === order.id)).toBe(true)

  // Underpaid transfer returns VerifyQrOrderResult with UNDERPAID_REVIEW_REQUIRED (Cách A)
  const tx1 = await recordBankTransactionAction(admin.id, {
    receivingAccount: 'VCB-1029384756',
    bankReference: 'BANK_UNDER_1',
    amount: 10_000_000,
    creditedAt: new Date().toISOString(),
    content: order.transferCode ?? '',
  })
  const underpaidResult = await verifyQrOrderAction(order.id, [tx1.id], admin.id)
  expect(underpaidResult.outcome).toBe('UNDERPAID_REVIEW_REQUIRED')
  expect(underpaidResult.missingAmount).toBe(7_600_000)

  // Top-up with overpayment confirms order and marks excess as PENDING refund
  const tx2 = await recordBankTransactionAction(admin.id, {
    receivingAccount: 'VCB-1029384756',
    bankReference: 'BANK_TOPUP_2',
    amount: 8_000_000,
    creditedAt: new Date().toISOString(),
    content: order.transferCode ?? '',
  })
  const confirmedResult = await verifyQrOrderAction(order.id, [tx2.id], admin.id)
  expect(confirmedResult.outcome).toBe('CONFIRMED')
  expect(confirmedResult.overpaidAmount).toBe(400_000)
  expect(confirmedResult.money.refundPending).toBe(400_000)

  // Refund excess and verify search filter
  const refunded = await updateBankRefundAction(tx2.id, admin.id, {
    status: 'REFUNDED',
    refundAmount: 400_000,
    refundReference: 'RF-TEST-01',
    note: 'Hoàn tiền thừa',
  })
  expect(refunded.refundStatus).toBe('REFUNDED')

  const filteredTxs = await fetchAdminBankTransactions({ refundStatus: 'REFUNDED', keyword: 'RF-TEST-01' })
  expect(filteredTxs.map(t => t.id)).toEqual([tx2.id])

  // Expire overdue QR order via mock adapter
  const b32 = mockStore.getState().variants.find(v => v.sku === 'B32')!
  mockStore.addToCart(customerA.id, b32.id, 1)
  const overdueOrder = mockStore.placeOrder({
    userId: customerA.id,
    recipientName: customerA.fullName,
    recipientPhone: customerA.phone,
    shippingAddress: customerA.address || 'TP.HCM',
    paymentMethod: 'QR',
    requestKey: 'req-payment-api-test-overdue',
  })
  setSimulatedClock('10:31')
  const expireResult = await runExpireOverdueQrAction()
  expect(expireResult.expiredCount).toBe(1)
  expect(expireResult.expiredOrderIds).toContain(overdueOrder.id)

  // Late payment on cancelled/expired order returns CANCELLED_LATE_PAYMENT
  const lateTx = await recordBankTransactionAction(admin.id, {
    receivingAccount: 'VCB-1029384756',
    bankReference: 'BANK_LATE_3',
    amount: overdueOrder.totalDue,
    creditedAt: new Date().toISOString(),
    content: overdueOrder.transferCode ?? '',
  })
  const lateResult = await verifyQrOrderAction(overdueOrder.id, [lateTx.id], admin.id)
  expect(lateResult.outcome).toBe('CANCELLED_LATE_PAYMENT')
  expect(lateResult.money.refundPending).toBe(overdueOrder.totalDue)
})

it('Payment pages and components read via feature API instead of importing mockStore directly', () => {
  const files = [
    resolve(import.meta.dirname, 'pages/OrderPaymentPage.tsx'),
    resolve(import.meta.dirname, 'pages/AdminPaymentsPage.tsx'),
    resolve(import.meta.dirname, 'components/QrPaymentPanel.tsx'),
    resolve(import.meta.dirname, 'components/BankMatchModal.tsx'),
    resolve(import.meta.dirname, 'components/RefundModal.tsx'),
  ]
  for (const file of files) {
    const source = readFileSync(file, 'utf8')
    expect(source, `${file} should not import mockStore directly`).not.toContain('mockStore')
  }
})
