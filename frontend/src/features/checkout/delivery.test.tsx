import {afterEach,expect,it,vi} from 'vitest'
import {renderToStaticMarkup} from 'react-dom/server'
import {httpClient} from '../../shared/api/httpClient'
import {fetchDeliveryOptions,fetchDeliverySettings,previewCheckout,placeCheckoutOrder} from './api'
import {deliveryQueryKey,millisecondsUntilExpiry,quoteMatchesContext} from './deliveryModel'
import {DeliverySelector} from './components/DeliverySelector'
import {OrderDeliverySummary} from '../order/components/OrderDeliverySummary'
import {OrderActionButtons} from '../order/components/OrderActionButtons'
import {OrderTimeline} from '../order/components/OrderTimeline'
import type {Order} from '../order/types'
import type {CheckoutQuote,DeliveryOptions,DeliverySettings} from './types'
afterEach(()=>vi.restoreAllMocks())
const delivery={quoteId:'7e478094-43db-4a21-a859-753cd60261f0',method:'STANDARD' as const,provider:'FIXTURE',originAddress:'Store',destinationAddress:'Điểm lab A',distanceMeters:5001,fee:23000,etaLabel:'1–2 ngày',policyVersion:'sample-v1'}
const quote={quoteId:delivery.quoteId,expiresAt:'2027-01-01T10:05:00Z',serverNow:'2027-01-01T10:00:00Z',delivery,items:[{cartItemId:7,variantId:12,quantity:1,unitPrice:20000000}],shippingFee:23000} as CheckoutQuote
const settings:DeliverySettings={originAddress:'Store',provider:'FIXTURE',policyVersion:'sample-v1',quoteTtlSeconds:300,destinations:[]}
const options:DeliveryOptions={shippingAddress:'Điểm lab A',provider:'FIXTURE',policyVersion:'sample-v1',options:[
  {method:'PICKUP',label:'Nhận tại cửa hàng',available:true,fee:0,distanceMeters:null,etaLabel:'Sau xác nhận',reason:null},
  {method:'STANDARD',label:'Giao tiêu chuẩn',available:true,fee:23000,distanceMeters:5001,etaLabel:'1–2 ngày',reason:null},
  {method:'EXPRESS',label:'Giao nhanh',available:false,fee:null,distanceMeters:null,etaLabel:'2–4 giờ',reason:'Không có tuyến'},
]}
it('sends shipping context and issued quote, never a client supplied distance or fee authority',async()=>{
  const post=vi.spyOn(httpClient,'post').mockResolvedValue({data:quote} as never),get=vi.spyOn(httpClient,'get').mockResolvedValue({data:settings} as never)
  await fetchDeliverySettings();expect(get).toHaveBeenCalledWith('/checkout/delivery-settings')
  await fetchDeliveryOptions('Điểm lab A');expect(post).toHaveBeenLastCalledWith('/checkout/delivery-options',{shippingAddress:'Điểm lab A'},{signal:undefined})
  await previewCheckout([7],null,{deliveryMethod:'STANDARD',shippingAddress:'Điểm lab A'})
  expect(post).toHaveBeenLastCalledWith('/checkout/preview',{cartItemIds:[7],voucherCode:null,deliveryMethod:'STANDARD',shippingAddress:'Điểm lab A'},{signal:undefined})
  await placeCheckoutOrder({requestKey:'request',quoteId:delivery.quoteId,deliveryMethod:'STANDARD',cartItemIds:[7],recipientName:'A',recipientPhone:'0901234567',shippingAddress:'Điểm lab A',paymentMethod:'COD',voucherCode:null,expectedQuote:{items:[{cartItemId:7,variantId:12,quantity:1,unitPrice:20000000}],discountAmount:0,shippingFee:23000,totalDue:20023000}})
  expect(post.mock.calls.at(-1)![1]).toMatchObject({quoteId:delivery.quoteId,deliveryMethod:'STANDARD',expectedQuote:{shippingFee:23000}})
  expect(post.mock.calls.at(-1)![1]).not.toHaveProperty('distanceMeters')
})
it('separates async keys by address/method and refuses a mismatching quote',()=>{
  expect(deliveryQueryKey(1,[7],null,'A','STANDARD',1)).not.toEqual(deliveryQueryKey(1,[7],null,'B','STANDARD',1))
  expect(deliveryQueryKey(1,[7],null,'A','STANDARD',1)).not.toEqual(deliveryQueryKey(1,[7],null,'A','EXPRESS',1))
  expect(quoteMatchesContext(quote,[7],'Điểm lab A','STANDARD')).toBe(true)
  expect(quoteMatchesContext(quote,[7],'Điểm lab B','STANDARD')).toBe(false)
  expect(quoteMatchesContext(quote,[7],'Điểm lab A','EXPRESS')).toBe(false)
  expect(quoteMatchesContext(quote,[8],'Điểm lab A','STANDARD')).toBe(false)
})
it('uses server lifetime minus monotonic elapsed duration, never browser wall clock',()=>{
  expect(millisecondsUntilExpiry(quote,0)).toBe(300000)
  expect(millisecondsUntilExpiry(quote,299999)).toBe(1)
  expect(millisecondsUntilExpiry(quote,300000)).toBe(0)
  expect(millisecondsUntilExpiry(quote,400000)).toBe(0)
})
it('keeps the request-start clock so a quote delayed beyond its lifetime is already expired on receipt',async()=>{
  let monotonic=1000
  vi.spyOn(performance,'now').mockImplementation(()=>monotonic)
  vi.spyOn(httpClient,'post').mockImplementation(async()=>{monotonic=302000;return {data:quote} as never})
  const received=await previewCheckout([7],null,{deliveryMethod:'STANDARD',shippingAddress:'Điểm lab A'})
  expect(received.requestStartedAt).toBe(1000)
  expect(millisecondsUntilExpiry(received,performance.now()-received.requestStartedAt)).toBe(0)
})
it('shows real option fees and disables unavailable delivery, with explicit fixture label',()=>{
  const html=renderToStaticMarkup(<DeliverySelector settings={settings} options={options} address="Điểm lab A" method="STANDARD" busy={false} loading={false} onAddress={()=>{}} onMethod={()=>{}} />)
  expect(html).toContain('23.000');expect(html).toContain('Mô phỏng');expect(html).toContain('Nhận tại cửa hàng')
  expect(html).toMatch(/disabled=""[^>]*aria-label="Giao nhanh"/)
  expect(html).not.toContain('Google đã xác minh')
})
it('renders stored method/ETA/fee and treats a legacy order without a snapshot honestly',()=>{
  const html=renderToStaticMarkup(<OrderDeliverySummary delivery={delivery} />)
  expect(html).toContain('Giao tiêu chuẩn');expect(html).toContain('23.000');expect(html).toContain('1–2 ngày');expect(html).toContain('Mô phỏng')
  expect(renderToStaticMarkup(<OrderDeliverySummary />)).toContain('Đơn cũ chưa có thông tin phương thức nhận')
})
it('offers pickup handoff instead of courier shipping and labels the pickup timeline',()=>{
  const order={status:'CONFIRMED',paymentMethod:'COD',delivery:{...delivery,method:'PICKUP'}} as Order
  const noop=()=>{}
  const html=renderToStaticMarkup(<OrderActionButtons order={order} onConfirmCod={noop} onCancel={noop} onShip={noop} onDeliver={noop} onReturning={noop} onCompleteReturn={noop} onPickup={noop}/>)
  expect(html).toContain('Bàn giao tại cửa hàng');expect(html).not.toContain('Bàn giao vận chuyển')
  const timeline=renderToStaticMarkup(<OrderTimeline deliveryMethod="PICKUP" history={[{id:1,orderId:1,fromStatus:'CONFIRMED',toStatus:'SHIPPING',actorId:1,actorName:'Admin',note:'Bàn giao',createdAt:'2027-01-01T10:00:00Z'}]}/>)
  expect(timeline).toContain('Bàn giao tại cửa hàng');expect(timeline).not.toContain('Đang giao')
})
