import { renderToStaticMarkup } from 'react-dom/server'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { setSimulatedClock } from '../../shared/utils/vnClock'
import { OrderMoneyBreakdown } from './components/OrderMoneyBreakdown'
import { WarrantyCard } from './components/WarrantyCard'
import {
  canCustomerCancelOrder,
  resolveCollectOnDelivery,
  resolveItemWarranty,
} from './orderViewModel'
import type { Order, OrderItem } from './types'

function sampleItem(overrides: Partial<OrderItem> = {}): OrderItem {
  return {
    id: 101,
    orderId: 1,
    variantId: 2,
    productId: 1,
    sku: 'A32',
    productName: 'Mẫu A15',
    configuration: 'i5 / 32 GB / 512 GB',
    unitPrice: 17_900_000,
    quantity: 1,
    lineTotal: 17_900_000,
    warrantyMonths: 12,
    ...overrides,
  }
}

function sampleOrder(overrides: Partial<Order> = {}): Order {
  return {
    id: 1,
    orderCode: 'DH1042',
    userId: 1,
    requestKey: '00000000-0000-0000-0000-000000000001',
    recipientName: 'Khách A',
    recipientPhone: '0901234567',
    shippingAddress: 'TP.HCM',
    paymentMethod: 'QR',
    status: 'PENDING',
    paymentStatus: 'UNPAID',
    voucherId: null,
    voucherCode: null,
    subtotal: 17_900_000,
    discountAmount: 0,
    shippingFee: 0,
    totalDue: 17_900_000,
    transferCode: 'LT1042',
    payBy: '2026-12-27T10:15:00+07:00',
    holdUntil: '2026-12-27T10:30:00+07:00',
    reportedAt: null,
    shippingTrackingCode: null,
    cancelReason: null,
    failureReason: null,
    deliveredAt: null,
    createdAt: '2026-12-27T10:00:00+07:00',
    items: [sampleItem()],
    history: [],
    ...overrides,
  }
}

afterEach(() => {
  vi.unstubAllEnvs()
  setSimulatedClock('10:00')
})

describe('canCustomerCancelOrder', () => {
  it('separates real API mode from demo clock and enforces payBy boundary (before, exact, after)', () => {
    // Đồng hồ demo mặc định là 15/04/2026 10:00, nhỏ hơn rất nhiều so với payBy 27/12/2026 10:15.
    setSimulatedClock('10:00')
    const qrOrder = sampleOrder({
      paymentMethod: 'QR',
      status: 'PENDING',
      paymentStatus: 'UNPAID',
      reportedAt: null,
      payBy: '2026-12-27T10:15:00+07:00',
      customerCancellable: true,
    })

    // Trước hạn 1 giây -> được hủy
    expect(
      canCustomerCancelOrder(qrOrder, {
        useMockClock: false,
        now: new Date('2026-12-27T10:14:59+07:00'),
      }),
    ).toBe(true)

    // Đúng mốc payBy -> không được hủy
    expect(
      canCustomerCancelOrder(qrOrder, {
        useMockClock: false,
        now: new Date('2026-12-27T10:15:00+07:00'),
      }),
    ).toBe(false)

    // Sau hạn 5 phút (10:20 ngày 27/12/2026) -> không được hủy dù đồng hồ demo là 15/04/2026
    expect(
      canCustomerCancelOrder(qrOrder, {
        useMockClock: false,
        now: new Date('2026-12-27T10:20:00+07:00'),
      }),
    ).toBe(false)

    // Nếu server trả customerCancellable=false -> luôn chặn kể cả đồng hồ máy khách đi chậm
    expect(
      canCustomerCancelOrder(
        { ...qrOrder, customerCancellable: false },
        { useMockClock: false, now: new Date('2026-12-27T10:10:00+07:00') },
      ),
    ).toBe(false)
  })

  it('blocks QR cancellation when REVIEW_REQUIRED even if reportedAt is null', () => {
    const reviewRequiredNoReport = sampleOrder({
      paymentMethod: 'QR',
      status: 'PENDING',
      paymentStatus: 'REVIEW_REQUIRED',
      reportedAt: null,
      payBy: '2026-12-27T10:15:00+07:00',
    })

    expect(
      canCustomerCancelOrder(reviewRequiredNoReport, {
        useMockClock: false,
        now: new Date('2026-12-27T10:05:00+07:00'),
      }),
    ).toBe(false)

    expect(
      canCustomerCancelOrder(reviewRequiredNoReport, {
        useMockClock: true,
        now: new Date('2026-12-27T10:05:00+07:00'),
      }),
    ).toBe(false)
  })

  it('allows COD cancellation only when PENDING and respects demo clock in mock mode', () => {
    expect(canCustomerCancelOrder(sampleOrder({ paymentMethod: 'COD', status: 'PENDING' }), { useMockClock: false })).toBe(true)
    expect(canCustomerCancelOrder(sampleOrder({ paymentMethod: 'COD', status: 'CONFIRMED' }), { useMockClock: false })).toBe(false)

    const mockQr = sampleOrder({
      paymentMethod: 'QR',
      status: 'PENDING',
      paymentStatus: 'UNPAID',
      payBy: '2026-04-15T10:15:00+07:00',
    })
    setSimulatedClock('10:00')
    expect(canCustomerCancelOrder(mockQr, { useMockClock: true })).toBe(true)
    setSimulatedClock('10:31')
    expect(canCustomerCancelOrder(mockQr, { useMockClock: true })).toBe(false)
  })
})

describe('WarrantyCard and resolveItemWarranty', () => {
  it('returns null and shows notice for undelivered orders', () => {
    const shippingOrder = sampleOrder({ status: 'SHIPPING', deliveredAt: null })
    expect(resolveItemWarranty(shippingOrder, shippingOrder.items[0], { useMockClock: false })).toBeNull()

    vi.stubEnv('VITE_REAL_MODULES', 'order')
    const html = renderToStaticMarkup(<WarrantyCard order={shippingOrder} />)
    expect(html).toContain('chưa phát sinh ngày bắt đầu bảo hành')
  })

  it('uses server warrantyExpiresOn and warrantyActive in real API mode instead of demo clock', () => {
    vi.stubEnv('VITE_REAL_MODULES', 'order')
    setSimulatedClock('10:00') // 15/04/2026 — nếu tính theo giờ demo sẽ báo nhầm là còn hạn!

    const expiredFromServer = sampleOrder({
      status: 'DELIVERED',
      deliveredAt: '2025-06-01T03:00:00Z',
      items: [
        sampleItem({
          warrantyMonths: 12,
          warrantyStartsOn: '2025-06-01',
          warrantyExpiresOn: '2026-06-01',
          warrantyActive: false,
        }),
      ],
    })

    const resolved = resolveItemWarranty(expiredFromServer, expiredFromServer.items[0], { useMockClock: false })
    expect(resolved).toEqual({
      startsOnLabel: '01/06/2025',
      expiresOnLabel: '01/06/2026',
      active: false,
    })

    const expiredHtml = renderToStaticMarkup(<WarrantyCard order={expiredFromServer} />)
    expect(expiredHtml).toContain('01/06/2025')
    expect(expiredHtml).toContain('01/06/2026')
    expect(expiredHtml).toContain('Đã hết hạn')
    expect(expiredHtml).not.toContain('Đang bảo hành')

    const activeLastDayFromServer = sampleOrder({
      status: 'DELIVERED',
      deliveredAt: '2025-06-01T03:00:00Z',
      items: [
        sampleItem({
          warrantyMonths: 12,
          warrantyStartsOn: '2025-06-01',
          warrantyExpiresOn: '2026-06-01',
          warrantyActive: true,
        }),
      ],
    })
    const activeHtml = renderToStaticMarkup(<WarrantyCard order={activeLastDayFromServer} />)
    expect(activeHtml).toContain('01/06/2026')
    expect(activeHtml).toContain('Đang bảo hành')
  })

  it('computes warranty active on the last day and expired on the next day in mock mode', () => {
    const delivered = sampleOrder({
      status: 'DELIVERED',
      deliveredAt: '2025-06-01T10:00:00+07:00',
      items: [sampleItem({ warrantyMonths: 12 })],
    })

    const lastDay = resolveItemWarranty(delivered, delivered.items[0], {
      useMockClock: true,
      now: new Date('2026-06-01T23:59:59+07:00'),
    })
    expect(lastDay).toEqual({
      startsOnLabel: '01/06/2025',
      expiresOnLabel: '01/06/2026',
      active: true,
    })

    const nextDay = resolveItemWarranty(delivered, delivered.items[0], {
      useMockClock: true,
      now: new Date('2026-06-02T00:00:00+07:00'),
    })
    expect(nextDay).toEqual({
      startsOnLabel: '01/06/2025',
      expiresOnLabel: '01/06/2026',
      active: false,
    })
  })
})

describe('resolveCollectOnDelivery', () => {
  it('reads money.collectOnDelivery directly from API response including explicit zero', () => {
    const apiZeroOnCodShipping = sampleOrder({
      paymentMethod: 'COD',
      status: 'SHIPPING',
      totalDue: 17_900_000,
      money: {
        totalDue: 17_900_000,
        received: 17_900_000,
        refundPending: 0,
        refunded: 0,
        collectOnDelivery: 0,
      },
    })
    expect(resolveCollectOnDelivery(apiZeroOnCodShipping)).toBe(0)

    const apiCollectCod = sampleOrder({
      paymentMethod: 'COD',
      status: 'SHIPPING',
      totalDue: 17_900_000,
      money: {
        totalDue: 17_900_000,
        received: 0,
        refundPending: 0,
        refunded: 0,
        collectOnDelivery: 17_900_000,
      },
    })
    expect(resolveCollectOnDelivery(apiCollectCod)).toBe(17_900_000)
  })

  it('computes mock fallback only for COD CONFIRMED or SHIPPING and returns 0 otherwise', () => {
    expect(resolveCollectOnDelivery(sampleOrder({ paymentMethod: 'COD', status: 'CONFIRMED', totalDue: 17_900_000 }))).toBe(17_900_000)
    expect(resolveCollectOnDelivery(sampleOrder({ paymentMethod: 'COD', status: 'SHIPPING', totalDue: 17_900_000 }))).toBe(17_900_000)
    expect(resolveCollectOnDelivery(sampleOrder({ paymentMethod: 'COD', status: 'PENDING', totalDue: 17_900_000 }))).toBe(0)
    expect(resolveCollectOnDelivery(sampleOrder({ paymentMethod: 'COD', status: 'DELIVERED', paymentStatus: 'PAID', totalDue: 17_900_000 }))).toBe(0)
    expect(resolveCollectOnDelivery(sampleOrder({ paymentMethod: 'COD', status: 'CANCELLED', totalDue: 17_900_000 }))).toBe(0)
    expect(resolveCollectOnDelivery(sampleOrder({ paymentMethod: 'QR', status: 'PENDING', paymentStatus: 'UNPAID', totalDue: 17_900_000 }))).toBe(0)
    expect(resolveCollectOnDelivery(sampleOrder({ paymentMethod: 'QR', status: 'CONFIRMED', paymentStatus: 'PAID', totalDue: 17_900_000 }))).toBe(0)
  })
})

describe('OrderMoneyBreakdown', () => {
  it('renders received, pending refund, and refunded rows in summary and inline variants without implying PAID', () => {
    const partialAndRefundMoney = {
      totalDue: 26_900_000,
      received: 26_900_000,
      refundPending: 20_000_000,
      refunded: 6_900_000,
      collectOnDelivery: 0,
    }

    const summaryHtml = renderToStaticMarkup(<OrderMoneyBreakdown money={partialAndRefundMoney} variant="summary" />)
    expect(summaryHtml).toContain('Tổng tiền đã nhận')
    expect(summaryHtml).not.toContain('Đã thanh toán')
    expect(summaryHtml).toContain('Khoản chờ hoàn tiền')
    expect(summaryHtml).toContain('Đã hoàn tiền')
    expect(summaryHtml).toContain('26.900.000')
    expect(summaryHtml).toContain('20.000.000')
    expect(summaryHtml).toContain('6.900.000')

    const inlineHtml = renderToStaticMarkup(<OrderMoneyBreakdown money={partialAndRefundMoney} variant="inline" />)
    expect(inlineHtml).toContain('Tổng tiền đã nhận:')
    expect(inlineHtml).not.toContain('Đã thanh toán:')
    expect(inlineHtml).toContain('Chờ hoàn tiền:')
    expect(inlineHtml).toContain('Đã hoàn tiền:')
  })

  it('renders nothing when money is absent or all received/refund amounts are zero', () => {
    expect(renderToStaticMarkup(<OrderMoneyBreakdown money={undefined} />)).toBe('')
    expect(
      renderToStaticMarkup(
        <OrderMoneyBreakdown
          money={{
            totalDue: 16_900_000,
            received: 0,
            refundPending: 0,
            refunded: 0,
            collectOnDelivery: 16_900_000,
          }}
        />,
      ),
    ).toBe('')
  })
})
