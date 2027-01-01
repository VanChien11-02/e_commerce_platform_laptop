import { getVnNow } from '../../shared/utils/vnClock'
import type { OrderPaymentDetail, QrOrderQueueItem, VerifyQrOrderResult } from './types'

export type QrPanelPhase =
  | 'CONFIRMED_PAID'
  | 'EXPIRED'
  | 'REVIEW_REQUIRED'
  | 'WAITING_VERIFICATION'
  | 'WAITING_TRANSFER'

export interface ResolvedQrPanelState {
  phase: QrPanelPhase
  payByPassed: boolean
  holdPassed: boolean
  qrVisible: boolean
  canReport: boolean
  canCancelUnpaid: boolean
}

export function computeEffectiveNow(
  serverNowIso: string,
  fetchedAtMs: number,
  clientNowMs: number,
  useMockClock: boolean,
): Date {
  if (useMockClock) {
    return getVnNow()
  }
  const serverBaseMs = new Date(serverNowIso).getTime()
  if (!Number.isFinite(serverBaseMs)) {
    return new Date(clientNowMs)
  }
  const elapsedMs = Math.max(0, clientNowMs - fetchedAtMs)
  return new Date(serverBaseMs + elapsedMs)
}

export function resolveQrPanelState(detail: OrderPaymentDetail, effectiveNow: Date): ResolvedQrPanelState {
  const nowMs = effectiveNow.getTime()
  const payByPassed = Boolean(detail.payBy && nowMs >= new Date(detail.payBy).getTime())
  const holdPassed = Boolean(detail.holdUntil && nowMs >= new Date(detail.holdUntil).getTime())

  const isConfirmedPaid = detail.paymentStatus === 'PAID' && detail.status !== 'CANCELLED'
  const isExpired =
    !isConfirmedPaid &&
    (detail.paymentStatus === 'EXPIRED' ||
      detail.status === 'CANCELLED' ||
      (detail.status === 'PENDING' && holdPassed))
  const isReviewRequired = !isConfirmedPaid && !isExpired && detail.paymentStatus === 'REVIEW_REQUIRED'
  const isWaitingVerification =
    !isConfirmedPaid &&
    !isExpired &&
    !isReviewRequired &&
    (Boolean(detail.reportedAt) || payByPassed || detail.paymentStatus === 'PENDING_VERIFICATION' || !detail.qrVisible)

  let phase: QrPanelPhase = 'WAITING_TRANSFER'
  if (isConfirmedPaid) phase = 'CONFIRMED_PAID'
  else if (isExpired) phase = 'EXPIRED'
  else if (isReviewRequired) phase = 'REVIEW_REQUIRED'
  else if (isWaitingVerification) phase = 'WAITING_VERIFICATION'

  const activeBeforePayBy = phase === 'WAITING_TRANSFER' && !payByPassed
  return {
    phase,
    payByPassed,
    holdPassed,
    qrVisible: activeBeforePayBy && detail.qrVisible,
    canReport: activeBeforePayBy && detail.canReport,
    canCancelUnpaid: activeBeforePayBy && detail.canCancelUnpaid,
  }
}

export function getNextPaymentMilestoneDelayMs(detail: OrderPaymentDetail, effectiveNowMs: number): number | null {
  if (detail.paymentMethod !== 'QR' || detail.status !== 'PENDING') {
    return null
  }
  if (detail.payBy) {
    const untilPayBy = new Date(detail.payBy).getTime() - effectiveNowMs
    if (untilPayBy > 0) return untilPayBy
  }
  if (detail.holdUntil) {
    const untilHold = new Date(detail.holdUntil).getTime() - effectiveNowMs
    if (untilHold > 0) return untilHold
  }
  return null
}

export function describeVerifyOutcome(result: VerifyQrOrderResult): {
  tone: 'success' | 'info' | 'error'
  message: string
} {
  if (result.outcome === 'CONFIRMED') {
    return {
      tone: 'success',
      message: result.message || `Đã xác nhận thanh toán cho đơn ${result.orderCode}.`,
    }
  }
  return {
    tone: 'info',
    message: result.message || `Đã ghi nhận kết quả đối chiếu (${result.outcome}) cho đơn ${result.orderCode}.`,
  }
}

export function getAdminQrActionConfig(order: QrOrderQueueItem): {
  label: string
  variant: 'primary' | 'outline'
} {
  if (order.status === 'PENDING') {
    return { label: 'Đối chiếu & Duyệt', variant: 'primary' }
  }
  if (order.status === 'CANCELLED') {
    return { label: 'Ghi nhận tiền về muộn', variant: 'outline' }
  }
  return { label: 'Ghi nhận chuyển trùng', variant: 'outline' }
}

export function resolveDefaultCreditedAtIso(useMockClock: boolean): string {
  return (useMockClock ? getVnNow() : new Date()).toISOString()
}
