export type { BankTransaction, BankTransactionStatus, Order, RefundStatus } from '../../shared/mock/types'
export type { RecordBankTxInput } from '../../shared/mock/mockStore'

export interface PaymentDetail {
  orderId:number;orderCode:string;status:string;paymentMethod:string;paymentStatus:string;transferCode:string|null;totalDue:number
  createdAt:string;payBy:string|null;holdUntil:string|null;reportedAt:string|null;serverNow:string;requestStartedAt:number
  qrVisible:boolean;canReport:boolean;canCancelUnpaid:boolean
  bankInfo:{bankName:string;accountNumber:string;receivingAccount:string;accountHolder:string;supportPhone:string}
  items:{id:number;variantId:number;sku:string;productName:string;quantity:number;unitPrice:number;lineTotal:number}[]
}
export interface TransferReport {
  orderId:number;orderCode:string;status:string;paymentStatus:string;reportedAt:string;payBy:string;holdUntil:string;alreadyReported:boolean
}
