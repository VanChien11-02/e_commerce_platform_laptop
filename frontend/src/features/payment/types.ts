import type {
  BankTransaction as MockBankTransaction,
  BankTransactionStatus,
  Order,
  OrderStatus,
  PaymentMethod,
  PaymentStatus,
  RefundStatus,
} from '../../shared/mock/types'
import type { RecordBankTxInput } from '../../shared/mock/mockStore'

export type {
  BankTransactionStatus,
  Order,
  OrderStatus,
  PaymentMethod,
  PaymentStatus,
  RecordBankTxInput,
  RefundStatus,
}

export interface BankTransaction extends Omit<MockBankTransaction, 'note'> {
  recordedAt?: string
  note: string | null
}

export interface OrderMoneySummary {
  totalDue: number
  received: number
  refundPending: number
  refunded: number
  collectOnDelivery: number
}

export interface BankInfo {
  bankName: string
  accountNumber: string
  receivingAccount: string
  accountHolder: string
  supportPhone: string
  vietqrBankBin?: string | null
  vietqrTemplate?: string | null
  vietqrImageUrl?: string | null
  vietqrPayload?: string | null
}

export interface OrderPaymentItemSummary {
  id: number
  variantId: number
  sku: string
  productName: string
  quantity: number
  unitPrice: number
  lineTotal: number
}

export interface CustomerMatchedTransaction {
  id: number
  bankReference: string
  amount: number
  content: string
  creditedAt: string
  status: BankTransactionStatus
  verifiedAt: string | null
  refundStatus: RefundStatus
  refundAmount: number
  refundReference: string | null
  refundedAt: string | null
  note: string | null
}

export interface OrderPaymentDetail {
  orderId: number
  orderCode: string
  status: OrderStatus
  paymentMethod: PaymentMethod
  paymentStatus: PaymentStatus
  transferCode: string | null
  totalDue: number
  createdAt: string
  payBy: string | null
  holdUntil: string | null
  reportedAt: string | null
  money: OrderMoneySummary
  bankInfo: BankInfo
  serverNow: string
  qrVisible: boolean
  canReport: boolean
  canCancelUnpaid: boolean
  items: OrderPaymentItemSummary[]
  matchedTransactions: CustomerMatchedTransaction[]
}

export type PaymentDetail = OrderPaymentDetail & { requestStartedAt: number }
export type TransferReport = ReportTransferResult

export interface QrOrderQueueItem {
  orderId: number
  orderCode: string
  userId: number
  status: OrderStatus
  paymentStatus: PaymentStatus
  transferCode: string | null
  totalDue: number
  createdAt: string
  payBy: string | null
  holdUntil: string | null
  reportedAt: string | null
  money: OrderMoneySummary
  items: OrderPaymentItemSummary[]
}

export interface ReportTransferResult {
  orderId: number
  orderCode: string
  status: OrderStatus
  paymentStatus: PaymentStatus
  reportedAt: string | null
  payBy: string | null
  holdUntil: string | null
  alreadyReported: boolean
}

export type VerifyQrOutcome =
  | 'CONFIRMED'
  | 'UNDERPAID_REVIEW_REQUIRED'
  | 'EXPIRED_LATE_PAYMENT'
  | 'CANCELLED_LATE_PAYMENT'
  | 'DUPLICATE_PAYMENT_PENDING_REFUND'

export interface VerifyQrOrderResult {
  outcome: VerifyQrOutcome
  message: string
  orderId: number
  orderCode: string
  orderStatus: OrderStatus
  paymentStatus: PaymentStatus
  totalDue: number
  netMatchedAmount: number
  missingAmount: number
  overpaidAmount: number
  money: OrderMoneySummary
  matchedTransactions: BankTransaction[]
}

export interface ExpireOverdueResult {
  expiredCount: number
  expiredOrderIds: number[]
}

export interface AdminQrOrderFilters {
  status?: OrderStatus
  paymentStatus?: PaymentStatus
}

export interface AdminBankTransactionFilters {
  status?: BankTransactionStatus
  refundStatus?: RefundStatus
  orderId?: number
  keyword?: string
}

export interface UpdateBankRefundInput {
  status: 'PENDING' | 'REFUNDED'
  refundAmount: number
  refundReference?: string
  note?: string
}
