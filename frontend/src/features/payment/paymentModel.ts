import {isModuleMockEnabled} from '../../shared/api/featureFlags'
import type {PaymentDetail} from './types'
export const canOpenRealPayment=()=>!isModuleMockEnabled('auth')&&!isModuleMockEnabled('order')&&!isModuleMockEnabled('payment')
export const canOpenPayment=()=>isModuleMockEnabled('auth')===isModuleMockEnabled('order')&&isModuleMockEnabled('auth')===isModuleMockEnabled('payment')
export const paymentQueryKey=(ownerId:number,orderId:number)=>['payment','detail',ownerId,orderId] as const
export function paymentState(detail:PaymentDetail,elapsedMs:number,fresh:boolean){
  const remaining=(target:string|null)=>{const budget=Date.parse(target??'')-Date.parse(detail.serverNow);return Number.isFinite(budget)&&Number.isFinite(elapsedMs)?Math.max(0,budget-Math.max(0,elapsedMs)):0}
  const payRemaining=remaining(detail.payBy),holdRemaining=remaining(detail.holdUntil)
  const ended=['CANCELLED','RETURNING','RETURNED'].includes(detail.status)||detail.paymentStatus==='EXPIRED'||(detail.status==='PENDING'&&holdRemaining<=0)
  const paid=detail.paymentStatus==='PAID'&&!ended
  const state=ended?'ended':paid?'paid':detail.paymentStatus==='REVIEW_REQUIRED'?'review':detail.reportedAt||detail.paymentStatus==='PENDING_VERIFICATION'||payRemaining<=0?'waitingVerification':'waitingTransfer'
  const active=fresh&&detail.paymentMethod==='QR'&&detail.status==='PENDING'&&detail.paymentStatus==='UNPAID'&&state==='waitingTransfer'
  return {state,payRemaining,holdRemaining,showQr:active&&detail.qrVisible,canReport:active&&detail.canReport,canCancel:active&&detail.canCancelUnpaid}
}
