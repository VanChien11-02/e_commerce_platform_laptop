import { isModuleMockEnabled } from '../../shared/api/featureFlags'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore, type RecordBankTxInput } from '../../shared/mock/mockStore'
import type { BankTransaction, Order } from './types'

export async function reportQrTransferAction(orderId: number, userId: number): Promise<Order> {
  if (isModuleMockEnabled('payment')) {
    return mockStore.reportQrTransferred(orderId, userId)
  }
  // TV4 nối POST /api/v1/orders/:id/payment/report
  const res = await httpClient.post<Order>(`/orders/${orderId}/payment/report`)
  return res.data
}

export async function recordBankTransactionAction(adminId: number, input: RecordBankTxInput): Promise<BankTransaction> {
  if (isModuleMockEnabled('payment')) {
    return mockStore.recordBankTransaction(adminId, input)
  }
  const res = await httpClient.post<BankTransaction>('/admin/payments/transactions', input)
  return res.data
}

export async function verifyQrOrderAction(orderId: number, txIds: number[], adminId: number): Promise<Order> {
  if (isModuleMockEnabled('payment')) {
    return mockStore.verifyQrOrderWithTransactions(orderId, txIds, adminId)
  }
  const res = await httpClient.post<Order>(`/admin/payments/orders/${orderId}/verify`, { transactionIds: txIds })
  return res.data
}

export async function updateBankRefundAction(
  txId: number,
  adminId: number,
  input: { status: 'PENDING' | 'REFUNDED'; refundAmount: number; refundReference?: string; note?: string },
): Promise<BankTransaction> {
  if (isModuleMockEnabled('payment')) {
    return mockStore.markBankTransactionRefund(txId, adminId, input)
  }
  const res = await httpClient.patch<BankTransaction>(`/admin/payments/transactions/${txId}/refund`, input)
  return res.data
}

export async function runExpireOverdueQrAction(): Promise<number> {
  if (isModuleMockEnabled('payment')) {
    return mockStore.expireOverdueQrOrders()
  }
  const res = await httpClient.post<{ expiredCount: number }>('/admin/payments/expire-overdue')
  return res.data.expiredCount
}
