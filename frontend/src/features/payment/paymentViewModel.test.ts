import { describe, expect, it } from 'vitest'
import {
  computeEffectiveNow,
  describeVerifyOutcome,
  getAdminQrActionConfig,
  getNextPaymentMilestoneDelayMs,
  resolveQrPanelState,
} from './paymentViewModel'
import type { OrderPaymentDetail, QrOrderQueueItem, VerifyQrOrderResult } from './types'

function makeDetail(overrides: Partial<OrderPaymentDetail> = {}): OrderPaymentDetail {
  return {
    orderId: 42,
    orderCode: 'DH1042',
    status: 'PENDING',
    paymentMethod: 'QR',
    paymentStatus: 'UNPAID',
    transferCode: 'LT1042',
    totalDue: 17_600_000,
    createdAt: '2026-12-30T03:00:00.000Z',
    payBy: '2026-12-30T03:15:00.000Z',
    holdUntil: '2026-12-30T03:30:00.000Z',
    reportedAt: null,
    money: {
      totalDue: 17_600_000,
      received: 0,
      refundPending: 0,
      refunded: 0,
      collectOnDelivery: 0,
    },
    bankInfo: {
      bankName: 'Vietcombank (VCB)',
      accountNumber: '1029384756',
      receivingAccount: 'VCB-1029384756',
      accountHolder: 'CONG TY LAPTOP STORE DEMO',
      supportPhone: '1900 1234 (Mô phỏng)',
    },
    serverNow: '2026-12-30T03:05:00.000Z',
    qrVisible: true,
    canReport: true,
    canCancelUnpaid: true,
    items: [],
    matchedTransactions: [],
    ...overrides,
  }
}

describe('paymentViewModel', () => {
  it('computes effective server time by adding elapsed client ms to serverNow in real mode', () => {
    const serverNow = '2026-12-30T03:05:00.000Z'
    const fetchedAtMs = 1_700_000_000_000
    const clientNowMs = fetchedAtMs + 12_000
    const effective = computeEffectiveNow(serverNow, fetchedAtMs, clientNowMs, false)
    expect(effective.toISOString()).toBe('2026-12-30T03:05:12.000Z')
  })

  it('transitions QR panel display phases accurately using server flags and deadlines', () => {
    const detail = makeDetail()

    // Before payBy: WAITING_TRANSFER with QR + report + cancel enabled
    const waiting = resolveQrPanelState(detail, new Date('2026-12-30T03:05:00.000Z'))
    expect(waiting.phase).toBe('WAITING_TRANSFER')
    expect(waiting.qrVisible).toBe(true)
    expect(waiting.canReport).toBe(true)
    expect(waiting.canCancelUnpaid).toBe(true)

    // After payBy, before holdUntil: WAITING_VERIFICATION (QR hidden, cancel & report disabled)
    const afterPayBy = resolveQrPanelState(detail, new Date('2026-12-30T03:15:00.000Z'))
    expect(afterPayBy.phase).toBe('WAITING_VERIFICATION')
    expect(afterPayBy.qrVisible).toBe(false)
    expect(afterPayBy.canReport).toBe(false)
    expect(afterPayBy.canCancelUnpaid).toBe(false)

    // At holdUntil: EXPIRED
    const expired = resolveQrPanelState(detail, new Date('2026-12-30T03:30:00.000Z'))
    expect(expired.phase).toBe('EXPIRED')

    // Underpaid REVIEW_REQUIRED: hides QR, disables report & customer cancel
    const underpaid = resolveQrPanelState(
      makeDetail({ paymentStatus: 'REVIEW_REQUIRED', qrVisible: false, canReport: false, canCancelUnpaid: false }),
      new Date('2026-12-30T03:06:00.000Z'),
    )
    expect(underpaid.phase).toBe('REVIEW_REQUIRED')
    expect(underpaid.qrVisible).toBe(false)
    expect(underpaid.canReport).toBe(false)

    // Confirmed PAID: CONFIRMED_PAID
    const paid = resolveQrPanelState(
      makeDetail({ status: 'CONFIRMED', paymentStatus: 'PAID', qrVisible: false, canReport: false, canCancelUnpaid: false }),
      new Date('2026-12-30T03:10:00.000Z'),
    )
    expect(paid.phase).toBe('CONFIRMED_PAID')
  })

  it('calculates next milestone refetch delay for payBy then holdUntil', () => {
    const detail = makeDetail()
    expect(getNextPaymentMilestoneDelayMs(detail, new Date('2026-12-30T03:14:50.000Z').getTime())).toBe(10_000)
    expect(getNextPaymentMilestoneDelayMs(detail, new Date('2026-12-30T03:20:00.000Z').getTime())).toBe(600_000)
    expect(getNextPaymentMilestoneDelayMs(detail, new Date('2026-12-30T03:30:00.000Z').getTime())).toBeNull()
  })

  it('maps all 5 VerifyQrOutcome values to user-facing toast tone and message', () => {
    const base: VerifyQrOrderResult = {
      outcome: 'CONFIRMED',
      message: 'Đã đối chiếu đủ tiền.',
      orderId: 42,
      orderCode: 'DH1042',
      orderStatus: 'CONFIRMED',
      paymentStatus: 'PAID',
      totalDue: 17_600_000,
      netMatchedAmount: 17_600_000,
      missingAmount: 0,
      overpaidAmount: 0,
      money: { totalDue: 17_600_000, received: 17_600_000, refundPending: 0, refunded: 0, collectOnDelivery: 0 },
      matchedTransactions: [],
    }

    expect(describeVerifyOutcome(base).tone).toBe('success')
    expect(describeVerifyOutcome({ ...base, outcome: 'UNDERPAID_REVIEW_REQUIRED', message: 'Thiếu 600.000 đ' })).toEqual({
      tone: 'info',
      message: 'Thiếu 600.000 đ',
    })
    expect(describeVerifyOutcome({ ...base, outcome: 'EXPIRED_LATE_PAYMENT', message: 'Quá hạn giữ' }).tone).toBe('info')
    expect(describeVerifyOutcome({ ...base, outcome: 'CANCELLED_LATE_PAYMENT', message: 'Tiền về sau hủy' }).tone).toBe('info')
    expect(describeVerifyOutcome({ ...base, outcome: 'DUPLICATE_PAYMENT_PENDING_REFUND', message: 'Chuyển trùng' }).tone).toBe('info')
  })

  it('exposes admin reconciliation action labels for PENDING, CANCELLED, and paid orders', () => {
    const baseQueue: QrOrderQueueItem = {
      orderId: 42,
      orderCode: 'DH1042',
      userId: 2,
      status: 'PENDING',
      paymentStatus: 'UNPAID',
      transferCode: 'LT1042',
      totalDue: 17_600_000,
      createdAt: '2026-12-30T03:00:00.000Z',
      payBy: '2026-12-30T03:15:00.000Z',
      holdUntil: '2026-12-30T03:30:00.000Z',
      reportedAt: null,
      money: { totalDue: 17_600_000, received: 0, refundPending: 0, refunded: 0, collectOnDelivery: 0 },
      items: [],
    }
    expect(getAdminQrActionConfig(baseQueue)).toEqual({ label: 'Đối chiếu & Duyệt', variant: 'primary' })
    expect(getAdminQrActionConfig({ ...baseQueue, status: 'CANCELLED' })).toEqual({
      label: 'Ghi nhận tiền về muộn',
      variant: 'outline',
    })
    expect(getAdminQrActionConfig({ ...baseQueue, status: 'CONFIRMED', paymentStatus: 'PAID' })).toEqual({
      label: 'Ghi nhận chuyển trùng',
      variant: 'outline',
    })
  })
})
