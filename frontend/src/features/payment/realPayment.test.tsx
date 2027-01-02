import {afterEach,expect,it,vi} from 'vitest'
import {renderToStaticMarkup} from 'react-dom/server'
import {isValidElement} from 'react'
import {matchRoutes} from 'react-router-dom'
import {httpClient} from '../../shared/api/httpClient'
import {fetchOrderPaymentDetail,reportOrderTransfer} from './api'
import {canOpenRealPayment,paymentState,paymentQueryKey} from './paymentModel'
import {PaymentSelector} from '../checkout/components/PaymentSelector'
import type {PaymentDetail} from './types'
afterEach(()=>{vi.restoreAllMocks();vi.unstubAllEnvs()})
const detail={orderId:42,orderCode:'DH42',status:'PENDING',paymentMethod:'QR',paymentStatus:'UNPAID',serverNow:'2027-01-02T03:00:00Z',payBy:'2027-01-02T03:15:00Z',holdUntil:'2027-01-02T03:30:00Z',reportedAt:null,qrVisible:true,canReport:true,canCancelUnpaid:true,requestStartedAt:1000} as PaymentDetail
it('reads real payment DTO with a request-start clock and sends report without claiming it is an Order',async()=>{
  vi.stubEnv('VITE_REAL_MODULES','auth,user,order,payment')
  let now=1000;vi.spyOn(performance,'now').mockImplementation(()=>now)
  const get=vi.spyOn(httpClient,'get').mockImplementation(async()=>{now=4000;return {data:detail} as never})
  const response=await fetchOrderPaymentDetail(42);expect(get).toHaveBeenCalledWith('/orders/42/payment');expect(response.requestStartedAt).toBe(1000)
  const report={orderId:42,paymentStatus:'PENDING_VERIFICATION',alreadyReported:false,payBy:detail.payBy,holdUntil:detail.holdUntil}
  const post=vi.spyOn(httpClient,'post').mockResolvedValue({data:report} as never)
  expect(await reportOrderTransfer(42)).toEqual(report);expect(post).toHaveBeenCalledWith('/orders/42/payment/report')
})
it.each([['auth,user,order,payment',true],['auth,user,order',false],['payment',false],['',false]])('gates real payment for %s',(modules,expected)=>{
  vi.stubEnv('VITE_USE_MOCK','true');vi.stubEnv('VITE_REAL_MODULES',modules);expect(canOpenRealPayment()).toBe(expected)
})
it('separates payment cache by owner and order',()=>{expect(paymentQueryKey(1,42)).not.toEqual(paymentQueryKey(2,42));expect(paymentQueryKey(1,42)).not.toEqual(paymentQueryKey(1,43))})
it('marks the payment route for the real payment access guard instead of leaving it demo-only',async()=>{
  const {routes}=await import('../../app/routes')
  const element=matchRoutes(routes,'/orders/42/payment')?.at(-1)?.route.element
  expect(isValidElement<{feature:string}>(element)&&element.props.feature).toBe('payment')
},15000)
it('hides the invitation at payBy, keeps verification until hold, and never extends server deadlines',()=>{
  expect(paymentState(detail,0,true)).toMatchObject({state:'waitingTransfer',showQr:true,canReport:true,canCancel:true,payRemaining:900000})
  expect(paymentState(detail,900000,true)).toMatchObject({state:'waitingVerification',showQr:false,canReport:false,holdRemaining:900000})
  expect(paymentState(detail,1800000,true)).toMatchObject({state:'ended',showQr:false,canReport:false,canCancel:false})
  expect(paymentState({...detail,reportedAt:detail.serverNow,paymentStatus:'PENDING_VERIFICATION',qrVisible:false,canReport:false,canCancelUnpaid:false},1000,true)).toMatchObject({state:'waitingVerification',showQr:false})
  expect(detail.payBy).toBe('2027-01-02T03:15:00Z')
})
it('includes transit time and fails closed when data is stale or server denies an action',()=>{
  expect(paymentState(detail,901000,true).showQr).toBe(false)
  expect(paymentState(detail,0,false)).toMatchObject({showQr:false,canReport:false,canCancel:false})
  expect(paymentState({...detail,qrVisible:false,canReport:false,canCancelUnpaid:false},0,true)).toMatchObject({showQr:false,canReport:false,canCancel:false})
})
it('does not invite another transfer for paid, cancelled, expired or mismatched-money orders',()=>{
  expect(paymentState({...detail,status:'CONFIRMED',paymentStatus:'PAID'},5000000,true)).toMatchObject({state:'paid',showQr:false,canReport:false})
  for(const change of [{status:'CANCELLED'},{paymentStatus:'EXPIRED'},{paymentStatus:'REVIEW_REQUIRED'}] as const)expect(paymentState({...detail,...change},0,true).showQr).toBe(false)
})
it('shows payment choices with server availability and retains a selected QR when unavailable',()=>{
  const html=renderToStaticMarkup(<PaymentSelector method="QR" qrEnabled={false} busy={false} onChange={()=>{}} />)
  expect(html).toContain('Thanh toán khi nhận hàng');expect(html).toContain('Chuyển khoản QR');expect(html).toMatch(/disabled=""[^>]*aria-label="Chuyển khoản QR"[^>]*aria-pressed="true"/)
  expect(html).toContain('08:00');expect(html).toContain('20:30')
})
