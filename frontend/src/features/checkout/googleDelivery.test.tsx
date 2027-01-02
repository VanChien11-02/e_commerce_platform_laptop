import {expect,it} from 'vitest'
import {renderToStaticMarkup} from 'react-dom/server'
import {canResolveDeliveryOptions} from './deliveryModel'
import {DeliverySelector} from './components/DeliverySelector'
import type {DeliveryOptions,DeliverySettings} from './types'
const address='227 Nguyễn Văn Cừ, TP.HCM'
const settings:DeliverySettings={provider:'GOOGLE',originAddress:'Cửa hàng',policyVersion:'sample',quoteTtlSeconds:300,destinations:[]}
it('Google requires an explicit check of the exact current address; typing, stale checks and pickup do not call upstream',()=>{
  expect(canResolveDeliveryOptions('GOOGLE',null,address,null,true)).toBe(false)
  expect(canResolveDeliveryOptions('GOOGLE',null,address,address,true)).toBe(true)
  expect(canResolveDeliveryOptions('GOOGLE','STANDARD',address+' mới',address,true)).toBe(false)
  expect(canResolveDeliveryOptions('GOOGLE','STANDARD',address,address,false)).toBe(false)
  expect(canResolveDeliveryOptions('GOOGLE','PICKUP',address,address,true)).toBe(false)
  expect(canResolveDeliveryOptions('FIXTURE',null,address,null,true)).toBe(true)
})
it('offers a Google check action and explains address sharing without exposing keys or fixture controls',()=>{
  const html=renderToStaticMarkup(<DeliverySelector settings={settings} address={address} method={null} busy={false} loading={false} onAddress={()=>{}} onMethod={()=>{}} onCheckAddress={()=>{}} />)
  expect(html).toContain('Kiểm tra địa chỉ');expect(html).toContain('gửi tới Google');expect(html).not.toContain('Địa chỉ mẫu');expect(html).not.toContain('API key')
})
it('attributes transient Google road distance near fees and disables check while resolving',()=>{
  const options:DeliveryOptions={provider:'GOOGLE',shippingAddress:address,policyVersion:'sample',options:[{method:'STANDARD',label:'Giao tiêu chuẩn',available:true,fee:23000,distanceMeters:5001,etaLabel:'1–2 ngày',reason:null}]}
  const html=renderToStaticMarkup(<DeliverySelector settings={settings} options={options} address={address} method="STANDARD" busy={false} loading={true} onAddress={()=>{}} onMethod={()=>{}} onCheckAddress={()=>{}} />)
  expect(html).toContain('Google Maps');expect(html).toContain('translate="no"');expect(html).toContain('5,001');expect(html).toContain('23.000');expect(html).toMatch(/disabled=""[^>]*>Kiểm tra địa chỉ/)
})
