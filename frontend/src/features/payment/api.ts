import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { AppApiError, httpClient } from '../../shared/api/httpClient'
import { mockStore, type RecordBankTxInput } from '../../shared/mock/mockStore'
import { STORE_BANK_INFO } from '../../shared/mock/seedData'
import type { BankTransaction as MockBankTransaction, Order } from '../../shared/mock/types'
import { getVnNow } from '../../shared/utils/vnClock'
import type {
  AdminBankTransactionFilters,
  AdminQrOrderFilters,
  BankInfo,
  BankTransaction,
  CustomerMatchedTransaction,
  ExpireOverdueResult,
  OrderMoneySummary,
  OrderPaymentDetail,
  PaymentDetail,
  TransferReport,
  OrderPaymentItemSummary,
  QrOrderQueueItem,
  ReportTransferResult,
  UpdateBankRefundInput,
  VerifyQrOrderResult,
} from './types'

const DEMO_BANK_INFO: BankInfo = {
  bankName: STORE_BANK_INFO.bankName,
  accountNumber: STORE_BANK_INFO.accountNumber,
  receivingAccount: STORE_BANK_INFO.receivingAccount,
  accountHolder: STORE_BANK_INFO.accountHolder,
  supportPhone: STORE_BANK_INFO.supportPhone,
}

function mapMockTransaction(tx: MockBankTransaction): BankTransaction {
  return {
    ...tx,
    note: tx.note || null,
  }
}

function mapCustomerTransaction(tx: MockBankTransaction): CustomerMatchedTransaction {
  return {
    id: tx.id,
    bankReference: tx.bankReference,
    amount: tx.amount,
    content: tx.content,
    creditedAt: tx.creditedAt,
    status: tx.status,
    verifiedAt: tx.verifiedAt,
    refundStatus: tx.refundStatus,
    refundAmount: tx.refundAmount,
    refundReference: tx.refundReference,
    refundedAt: tx.refundedAt,
    note: tx.note || null,
  }
}

function mapOrderItems(order: Order): OrderPaymentItemSummary[] {
  return order.items.map(item => ({
    id: item.id,
    variantId: item.variantId,
    sku: item.sku,
    productName: item.productName,
    quantity: item.quantity,
    unitPrice: item.unitPrice,
    lineTotal: item.lineTotal,
  }))
}

function computeMockOrderMoney(order: Order, allTransactions: MockBankTransaction[]): OrderMoneySummary {
  const verified = allTransactions.filter(tx => tx.orderId === order.id && tx.status === 'VERIFIED')
  const received =
    order.paymentMethod === 'COD' && order.paymentStatus === 'PAID'
      ? order.totalDue
      : verified.reduce((sum, tx) => sum + tx.amount, 0)
  const refundPending = verified
    .filter(tx => tx.refundStatus === 'PENDING')
    .reduce((sum, tx) => sum + tx.refundAmount, 0)
  const refunded = verified
    .filter(tx => tx.refundStatus === 'REFUNDED')
    .reduce((sum, tx) => sum + tx.refundAmount, 0)
  const collectOnDelivery =
    order.paymentMethod === 'COD' && (order.status === 'CONFIRMED' || order.status === 'SHIPPING')
      ? order.totalDue
      : 0

  return {
    totalDue: order.totalDue,
    received,
    refundPending,
    refunded,
    collectOnDelivery,
  }
}

function mapMockOrderPaymentDetail(order: Order): OrderPaymentDetail {
  const now = getVnNow()
  const state = mockStore.getState()
  const verifiedTxs = state.bankTransactions
    .filter(tx => tx.orderId === order.id && tx.status === 'VERIFIED')
    .sort((a, b) => new Date(b.creditedAt).getTime() - new Date(a.creditedAt).getTime() || b.id - a.id)

  const waitingTransfer =
    order.paymentMethod === 'QR' &&
    order.status === 'PENDING' &&
    order.paymentStatus === 'UNPAID' &&
    order.reportedAt === null &&
    order.payBy !== null &&
    now.getTime() < new Date(order.payBy).getTime()

  return {
    orderId: order.id,
    orderCode: order.orderCode,
    status: order.status,
    paymentMethod: order.paymentMethod,
    paymentStatus: order.paymentStatus,
    transferCode: order.transferCode,
    totalDue: order.totalDue,
    createdAt: order.createdAt,
    payBy: order.payBy,
    holdUntil: order.holdUntil,
    reportedAt: order.reportedAt,
    money: computeMockOrderMoney(order, state.bankTransactions),
    bankInfo: DEMO_BANK_INFO,
    serverNow: now.toISOString(),
    qrVisible: waitingTransfer,
    canReport: waitingTransfer,
    canCancelUnpaid: waitingTransfer,
    items: mapOrderItems(order),
    matchedTransactions: verifiedTxs.map(mapCustomerTransaction),
  }
}

function mapMockQueueItem(order: Order, allTransactions: MockBankTransaction[]): QrOrderQueueItem {
  return {
    orderId: order.id,
    orderCode: order.orderCode,
    userId: order.userId,
    status: order.status,
    paymentStatus: order.paymentStatus,
    transferCode: order.transferCode,
    totalDue: order.totalDue,
    createdAt: order.createdAt,
    payBy: order.payBy,
    holdUntil: order.holdUntil,
    reportedAt: order.reportedAt,
    money: computeMockOrderMoney(order, allTransactions),
    items: mapOrderItems(order),
  }
}

function buildMockVerifyResult(
  orderId: number,
  outcome: VerifyQrOrderResult['outcome'],
  message: string,
  matchedTxIds: number[],
): VerifyQrOrderResult {
  const state = mockStore.getState()
  const order = state.orders.find(o => o.id === orderId)!
  const money = computeMockOrderMoney(order, state.bankTransactions)
  const verifiedForOrder = state.bankTransactions.filter(tx => tx.orderId === order.id && tx.status === 'VERIFIED')
  const matchedTransactions = state.bankTransactions
    .filter(tx => matchedTxIds.includes(tx.id))
    .map(mapMockTransaction)

  const netMatched = verifiedForOrder.reduce((sum, tx) => sum + tx.amount - tx.refundAmount, 0)
  const missingAmount = outcome === 'UNDERPAID_REVIEW_REQUIRED' ? Math.max(0, order.totalDue - netMatched) : 0
  const overpaidAmount =
    outcome === 'CONFIRMED'
      ? matchedTransactions.reduce((sum, tx) => sum + tx.refundAmount, 0)
      : 0

  return {
    outcome,
    message,
    orderId: order.id,
    orderCode: order.orderCode,
    orderStatus: order.status,
    paymentStatus: order.paymentStatus,
    totalDue: order.totalDue,
    netMatchedAmount: outcome === 'CONFIRMED' ? order.totalDue : netMatched,
    missingAmount,
    overpaidAmount,
    money,
    matchedTransactions,
  }
}

export async function fetchOrderPaymentDetail(orderId: number, actorId?: number): Promise<PaymentDetail> {
  const requestStartedAt=performance.now()
  if (isModuleMockEnabled('payment')) {
    if(actorId==null)throw new AppApiError({status:401,code:'AUTH_REQUIRED',message:'Cần đăng nhập để đọc thanh toán.'})
    const order = mockStore.getOrderById(orderId, actorId)
    return {...mapMockOrderPaymentDetail(order),requestStartedAt}
  }
  const res = await httpClient.get<OrderPaymentDetail>(`/orders/${orderId}/payment`)
  return {...res.data,requestStartedAt}
}

export async function reportOrderTransfer(orderId:number):Promise<TransferReport>{
  return (await httpClient.post<TransferReport>(`/orders/${orderId}/payment/report`)).data
}

export async function reportQrTransferAction(orderId: number, userId: number): Promise<ReportTransferResult> {
  if (isModuleMockEnabled('payment')) {
    const existing = mockStore.getOrderById(orderId, userId)
    const now = getVnNow()
    if (
      existing.paymentMethod === 'QR' &&
      existing.status === 'PENDING' &&
      existing.reportedAt !== null &&
      existing.holdUntil !== null &&
      now.getTime() < new Date(existing.holdUntil).getTime()
    ) {
      return {
        orderId: existing.id,
        orderCode: existing.orderCode,
        status: existing.status,
        paymentStatus: existing.paymentStatus,
        reportedAt: existing.reportedAt,
        payBy: existing.payBy,
        holdUntil: existing.holdUntil,
        alreadyReported: true,
      }
    }
    if (existing.paymentStatus === 'REVIEW_REQUIRED') {
      throw new AppApiError({
        status: 400,
        code: 'INVALID_QR_STATE',
        message: 'Đơn đang ở trạng thái cần đối chiếu thêm, không thể báo chuyển lại.',
      })
    }
    const updated = mockStore.reportQrTransferred(orderId, userId)
    return {
      orderId: updated.id,
      orderCode: updated.orderCode,
      status: updated.status,
      paymentStatus: updated.paymentStatus,
      reportedAt: updated.reportedAt,
      payBy: updated.payBy,
      holdUntil: updated.holdUntil,
      alreadyReported: false,
    }
  }
  const res = await httpClient.post<ReportTransferResult>(`/orders/${orderId}/payment/report`)
  return res.data
}

export async function fetchAdminQrOrders(filters?: AdminQrOrderFilters): Promise<QrOrderQueueItem[]> {
  if (isModuleMockEnabled('payment')) {
    const state = mockStore.getState()
    const filtered = state.orders.filter(order => {
      if (order.paymentMethod !== 'QR') return false
      if (filters?.status && order.status !== filters.status) return false
      if (filters?.paymentStatus && order.paymentStatus !== filters.paymentStatus) return false
      return true
    })
    filtered.sort((a, b) => {
      const aPending = a.status === 'PENDING' ? 0 : 1
      const bPending = b.status === 'PENDING' ? 0 : 1
      if (aPending !== bPending) return aPending - bPending
      if (aPending === 0) {
        const ha = a.holdUntil ? new Date(a.holdUntil).getTime() : Number.POSITIVE_INFINITY
        const hb = b.holdUntil ? new Date(b.holdUntil).getTime() : Number.POSITIVE_INFINITY
        if (ha !== hb) return ha - hb
      }
      const createdDiff = new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime()
      return createdDiff !== 0 ? createdDiff : b.id - a.id
    })
    return filtered.map(order => mapMockQueueItem(order, state.bankTransactions))
  }
  const params: Record<string, string> = {}
  if (filters?.status) params.status = filters.status
  if (filters?.paymentStatus) params.paymentStatus = filters.paymentStatus
  const res = await httpClient.get<QrOrderQueueItem[]>('/admin/payments/orders', {
    params: Object.keys(params).length > 0 ? params : undefined,
  })
  return res.data
}

export async function fetchAdminBankTransactions(filters?: AdminBankTransactionFilters): Promise<BankTransaction[]> {
  if (isModuleMockEnabled('payment')) {
    const keyword = filters?.keyword?.trim().toLowerCase() ?? ''
    const filtered = mockStore.getState().bankTransactions.filter(tx => {
      if (filters?.status && tx.status !== filters.status) return false
      if (filters?.refundStatus && tx.refundStatus !== filters.refundStatus) return false
      if (filters?.orderId !== undefined && tx.orderId !== filters.orderId) return false
      if (keyword) {
        const haystack = [tx.bankReference, tx.content, tx.note, tx.refundReference ?? ''].join(' ').toLowerCase()
        if (!haystack.includes(keyword)) return false
      }
      return true
    })
    filtered.sort((a, b) => new Date(b.creditedAt).getTime() - new Date(a.creditedAt).getTime() || b.id - a.id)
    return filtered.map(mapMockTransaction)
  }
  const params: Record<string, string | number> = {}
  if (filters?.status) params.status = filters.status
  if (filters?.refundStatus) params.refundStatus = filters.refundStatus
  if (filters?.orderId !== undefined) params.orderId = filters.orderId
  if (filters?.keyword?.trim()) params.keyword = filters.keyword.trim()
  const res = await httpClient.get<BankTransaction[]>('/admin/payments/transactions', {
    params: Object.keys(params).length > 0 ? params : undefined,
  })
  return res.data
}

export async function recordBankTransactionAction(adminId: number, input: RecordBankTxInput): Promise<BankTransaction> {
  const payload: RecordBankTxInput = {
    receivingAccount: input.receivingAccount.trim(),
    bankReference: input.bankReference.trim().toUpperCase(),
    amount: Math.round(input.amount),
    creditedAt: input.creditedAt,
    content: input.content.trim(),
    ...(input.note?.trim() ? { note: input.note.trim() } : {}),
  }
  if (isModuleMockEnabled('payment')) {
    return mapMockTransaction(mockStore.recordBankTransaction(adminId, payload))
  }
  const res = await httpClient.post<BankTransaction>('/admin/payments/transactions', payload)
  return res.data
}

export async function verifyQrOrderAction(
  orderId: number,
  txIds: number[],
  adminId: number,
): Promise<VerifyQrOrderResult> {
  const uniqueIds = Array.from(new Set(txIds))
  if (isModuleMockEnabled('payment')) {
    const beforeOrder = mockStore.getOrderById(orderId, adminId)
    if (
      beforeOrder.paymentMethod === 'QR' &&
      ['CONFIRMED', 'SHIPPING', 'DELIVERED', 'RETURNING', 'RETURNED'].includes(beforeOrder.status)
    ) {
      throw new AppApiError({
        status: 400,
        code: 'MOCK_DUPLICATE_UNSUPPORTED',
        message: 'Trong chế độ demo mock, vui lòng ghi nhận khoản thu rồi đánh dấu hoàn trực tiếp ở tab Giao dịch ngân hàng.',
      })
    }
    const wasCancelled = beforeOrder.status === 'CANCELLED'
    try {
      mockStore.verifyQrOrderWithTransactions(orderId, uniqueIds, adminId)
      if (wasCancelled) {
        return buildMockVerifyResult(
          orderId,
          'CANCELLED_LATE_PAYMENT',
          `Đơn ${beforeOrder.orderCode} đã hủy. Khoản tiền về muộn đã được gắn vào đơn gốc và chuyển sang Chờ hoàn thủ công.`,
          uniqueIds,
        )
      }
      const result = buildMockVerifyResult(
        orderId,
        'CONFIRMED',
        `Đã đối chiếu đủ tiền và xác nhận đơn ${beforeOrder.orderCode}.`,
        uniqueIds,
      )
      if (result.overpaidAmount > 0) {
        return {
          ...result,
          message: `Đã xác nhận đơn ${beforeOrder.orderCode}. Phần chuyển thừa ${result.overpaidAmount.toLocaleString('vi-VN')} đ đã được đánh dấu Chờ hoàn thủ công.`,
        }
      }
      return result
    } catch (err) {
      if (err instanceof AppApiError && err.code === 'UNDERPAID') {
        return buildMockVerifyResult(orderId, 'UNDERPAID_REVIEW_REQUIRED', err.message, uniqueIds)
      }
      if (err instanceof AppApiError && err.code === 'QR_HOLD_EXPIRED') {
        return buildMockVerifyResult(orderId, 'EXPIRED_LATE_PAYMENT', err.message, uniqueIds)
      }
      throw err
    }
  }
  const res = await httpClient.post<VerifyQrOrderResult>(`/admin/payments/orders/${orderId}/verify`, {
    transactionIds: uniqueIds,
  })
  return res.data
}

export async function updateBankRefundAction(
  txId: number,
  adminId: number,
  input: UpdateBankRefundInput,
): Promise<BankTransaction> {
  const trimmedRef = input.refundReference?.trim().toUpperCase()
  const trimmedNote = input.note?.trim()
  const payload: UpdateBankRefundInput = {
    status: input.status,
    refundAmount: Math.round(input.refundAmount),
    ...(input.status === 'REFUNDED' && trimmedRef ? { refundReference: trimmedRef } : {}),
    ...(trimmedNote ? { note: trimmedNote } : {}),
  }
  if (isModuleMockEnabled('payment')) {
    return mapMockTransaction(mockStore.markBankTransactionRefund(txId, adminId, payload))
  }
  const res = await httpClient.patch<BankTransaction>(`/admin/payments/transactions/${txId}/refund`, payload)
  return res.data
}

export async function runExpireOverdueQrAction(): Promise<ExpireOverdueResult> {
  if (isModuleMockEnabled('payment')) {
    const beforePendingIds = new Set(
      mockStore
        .getState()
        .orders.filter(o => o.paymentMethod === 'QR' && o.status === 'PENDING')
        .map(o => o.id),
    )
    const expiredCount = mockStore.expireOverdueQrOrders()
    const expiredOrderIds = mockStore
      .getState()
      .orders.filter(o => beforePendingIds.has(o.id) && o.status === 'CANCELLED' && o.paymentStatus === 'EXPIRED')
      .map(o => o.id)
    return { expiredCount, expiredOrderIds }
  }
  const res = await httpClient.post<ExpireOverdueResult>('/admin/payments/expire-overdue')
  return res.data
}
