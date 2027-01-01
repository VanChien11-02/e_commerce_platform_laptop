import assert from 'node:assert/strict'
import path from 'node:path'
import { randomUUID } from 'node:crypto'
import { orderInput } from './api-runners.mjs'
import { mutateBatch, snapshot } from './fixtures.mjs'
import { waitFor } from './browser.mjs'
const previewPath='/api/v1/checkout/preview',optionsPath='/api/v1/checkout/delivery-options'
const post=(batch,name,input)=>batch.actors[name].session.post('/checkout/orders',input)
const status=(r,expected,code)=>{assert.equal(r.status,expected,JSON.stringify(r.body));if(code)assert.equal(r.body.code,code)}
async function address(batch,code){const settings=await batch.actors.a.session.get('/checkout/delivery-settings');status(settings,200);return settings.body.destinations.find(d=>d.code===code).address}
async function ready(page){await waitFor(()=>page.getByRole('button',{name:'Đặt đơn COD',exact:true}).isEnabled(),'Chưa có báo giá giao hàng hợp lệ.')}
export const deliveryApiRunners={
  async G01({db,batch,check}){
    for(const [name,method,destination,fee] of [['a','STANDARD','NEAR',20000],['b','EXPRESS','MEDIUM',85000]]){
      const input=await orderInput(batch,name,{method,destination});assert.equal(input.expectedQuote.shippingFee,fee)
      const created=await post(batch,name,input);status(created,200)
      const reloaded=await batch.actors[name].session.get('/orders/'+created.body.id);status(reloaded,200)
      assert.equal(reloaded.body.shippingFee,fee);assert.equal(reloaded.body.delivery.method,method);assert.equal(reloaded.body.delivery.provider,'FIXTURE');assert.equal(reloaded.body.delivery.destinationAddress,input.shippingAddress)
      check('Snapshot giao hàng còn nguyên sau GET lại',{orderId:created.body.id,method,fee,totalDue:created.body.totalDue})
    }
    assert.deepEqual((await snapshot(db,batch)).orders.map(o=>o.shipping_fee),[20000,85000])
  },
  async G05({db,batch,check}){
    const session=batch.actors.a.session,input=await orderInput(batch)
    for(const code of ['AMBIGUOUS','NO_ROUTE','TIMEOUT','QUOTA']){
      const shippingAddress=await address(batch,code),options=await session.post('/checkout/delivery-options',{shippingAddress});status(options,200)
      for(const option of options.body.options.filter(o=>o.method!=='PICKUP')){assert.equal(option.available,false);assert.equal(option.fee,null)}
      assert.equal(options.body.options.find(o=>o.method==='PICKUP').fee,0)
      const r=await session.post('/checkout/preview',{cartItemIds:input.cartItemIds,deliveryMethod:'STANDARD',shippingAddress});status(r,409,'DELIVERY_UNAVAILABLE')
      check('Lỗi tuyến không thành giao hàng miễn phí',{fixture:code,http:r.status})
    }
    assert.equal((await snapshot(db,batch)).orders.length,0)
    const created=await post(batch,'a',input);status(created,200);assert.equal(created.body.delivery.method,'PICKUP');assert.equal(created.body.shippingFee,0)
  },
  async D01({batch,check}){
    const input=await orderInput(batch,'a',{method:'STANDARD',destination:'OVER_5KM'});assert.equal(input.expectedQuote.shippingFee,23000)
    const created=await post(batch,'a',input);status(created,200);assert.equal(created.body.totalDue,20023000);assert.equal(created.body.delivery.distanceMeters,5001)
    check('Làm tròn phần km vượt lên',{orderId:created.body.id,meters:5001,fee:created.body.shippingFee,totalDue:created.body.totalDue})
  },
  async D02({db,batch,check}){
    const session=batch.actors.a.session,input=await orderInput(batch)
    for(const [code,method] of [['OVER_20KM','EXPRESS'],['OUTSIDE','STANDARD']]){
      const shippingAddress=await address(batch,code),r=await session.post('/checkout/delivery-options',{shippingAddress});status(r,200)
      assert.equal(r.body.options.find(o=>o.method===method).available,false)
      if(code==='OVER_20KM')assert.equal(r.body.options.find(o=>o.method==='STANDARD').fee,68000)
      status(await session.post('/checkout/preview',{cartItemIds:input.cartItemIds,deliveryMethod:method,shippingAddress}),409,'DELIVERY_UNAVAILABLE')
      check('Khóa phương thức ngoài vùng',{fixture:code,method})
    }
    assert.equal((await snapshot(db,batch)).orders.length,0)
  },
  async D03({db,batch,check}){
    const before=await snapshot(db,batch),input=await orderInput(batch,'a',{method:'STANDARD'})
    status(await post(batch,'a',{...input,expectedQuote:{...input.expectedQuote,shippingFee:0,totalDue:20000000}}),409,'CHECKOUT_QUOTE_CHANGED')
    status(await post(batch,'a',{...input,shippingAddress:await address(batch,'MEDIUM')}),409,'CHECKOUT_QUOTE_CHANGED')
    status(await post(batch,'a',{...input,deliveryMethod:'EXPRESS'}),409,'CHECKOUT_QUOTE_CHANGED')
    status(await post(batch,'b',{...input,requestKey:randomUUID()}),404,'CHECKOUT_QUOTE_NOT_FOUND')
    for(const field of ['distanceMeters','fee'])status(await post(batch,'a',{...input,[field]:0}),400)
    const after=await snapshot(db,batch);assert.deepEqual(after.orders,before.orders);assert.deepEqual(after.cart,before.cart)
    check('Phí, địa chỉ, phương thức và quote owner đều được server kiểm tra; không tạo đơn')
  },
}
export const deliveryBrowserRunners={
  async G03({db,batch,browsers,gateway,headed,evidence,check}){
    const input=await orderInput(batch);await mutateBatch(db,batch,{action:'quote-expire'})
    status(await post(batch,'a',input),409,'CHECKOUT_QUOTE_EXPIRED');assert.equal((await snapshot(db,batch)).orders.length,0)
    check('Đồng hồ DB từ chối báo giá hết hạn, giữ giỏ')
    const page=await browsers.openActor('a',batch,{headed}),pickup=page.getByRole('button',{name:'Nhận tại cửa hàng',exact:true})
    await waitFor(()=>pickup.isEnabled(),'Chưa tải settings.')
    // Chỉ tiến clock đơn điệu của UI, giữ timeout mạng thật để không biến ca TTL thành lỗi kết nối.
    await page.evaluate(()=>{const realNow=performance.now.bind(performance);window.__labElapsedMs=0;Object.defineProperty(performance,'now',{configurable:true,value:()=>realNow()+window.__labElapsedMs})})
    gateway.faults.add({method:'POST',path:previewPath,kind:'delay-after',delayMs:1800})
    const start=gateway.events.at(-1)?.id||0;await pickup.click()
    const held=await waitFor(()=>gateway.events.find(e=>e.id>start&&e.path===previewPath&&e.backendAt),'Chưa giữ được quote đã phát.')
    await mutateBatch(db,batch,{action:'quote-expire'})
    await page.evaluate(()=>{window.__labElapsedMs=301000}) // Response vẫn bị giữ, payload API không bị sửa.
    await waitFor(()=>held.respondedAt,'Quote chậm chưa trả.')
    await page.getByText('Báo giá đã hết hạn.',{exact:true}).waitFor({timeout:5000}).catch(async error=>{
      await page.screenshot({path:path.join(evidence,'quote-transit-failure.png'),fullPage:true})
      const displayed=await page.getByRole('heading',{name:'Báo giá từ cửa hàng',exact:true}).locator('..').innerText()
      throw new Error(error.message+'\n'+displayed)
    });assert.equal(await page.getByRole('button',{name:'Đặt đơn COD',exact:true}).isDisabled(),true)
    assert.equal(gateway.events.filter(e=>e.id>start&&e.method==='POST'&&e.path==='/api/v1/checkout/orders').length,0)
    await page.screenshot({path:path.join(evidence,'quote-expired.png'),fullPage:true})
    await page.getByRole('button',{name:'Lấy báo giá mới',exact:true}).click()
    const consent=page.getByRole('button',{name:'Đồng ý thông tin mới',exact:true});await waitFor(()=>consent.isEnabled(),'Chưa có quote mới.')
    assert.equal(await page.getByRole('button',{name:'Đặt đơn COD',exact:true}).isDisabled(),true)
    await consent.click();await ready(page);assert.equal((await snapshot(db,batch)).orders.length,0)
    check('Quote chậm qua TTL đến nơi đã bị khóa; tính cả thời gian truyền, lấy mới cần đồng ý, không tự POST',{heldEventId:held.id,simulatedTransitMs:301000})
  },
  async G04({db,batch,browsers,gateway,headed,evidence,check}){
    const page=await browsers.openActor('a',batch,{headed}),select=page.getByRole('combobox',{name:/Địa chỉ mẫu \(lab\)/})
    gateway.faults.add({method:'POST',path:optionsPath,kind:'delay-after',delayMs:1800})
    gateway.faults.add({method:'POST',path:optionsPath,kind:'delay-after',delayMs:100})
    let start=gateway.events.at(-1)?.id||0
    await select.selectOption(await address(batch,'MEDIUM'))
    const oldOptions=await waitFor(()=>gateway.events.find(e=>e.id>start&&e.path===optionsPath&&e.backendAt),'Chưa giữ options cũ.')
    await select.selectOption(await address(batch,'OVER_5KM'))
    const nextOptions=await waitFor(()=>gateway.events.find(e=>e.id>oldOptions.id&&e.path===optionsPath&&e.respondedAt),'Chưa trả options mới.')
    await waitFor(()=>oldOptions.respondedAt,'Options cũ chưa kết thúc.');assert.ok(nextOptions.respondedAt<oldOptions.respondedAt)
    const standard=page.getByRole('button',{name:'Giao tiêu chuẩn',exact:true}),express=page.getByRole('button',{name:'Giao nhanh',exact:true})
    await waitFor(()=>standard.isEnabled(),'Chưa có options mới.');assert.match(await standard.innerText(),/23\.000/)
    gateway.faults.add({method:'POST',path:previewPath,kind:'delay-after',delayMs:1800})
    gateway.faults.add({method:'POST',path:previewPath,kind:'delay-after',delayMs:100})
    start=gateway.events.at(-1)?.id||0;await standard.click()
    const old=await waitFor(()=>gateway.events.find(e=>e.id>start&&e.path===previewPath&&e.backendAt),'Chưa giữ preview tiêu chuẩn.')
    await express.click()
    const next=await waitFor(()=>gateway.events.find(e=>e.id>old.id&&e.path===previewPath&&e.respondedAt),'Chưa nhận preview nhanh.')
    await waitFor(()=>old.respondedAt,'Preview cũ chưa kết thúc.');assert.ok(next.respondedAt<old.respondedAt);await ready(page)
    assert.equal(await express.getAttribute('aria-pressed'),'true');assert.match(await express.innerText(),/50\.000/)
    await page.screenshot({path:path.join(evidence,'delivery-async.png'),fullPage:true})
    await page.getByRole('button',{name:'Đặt đơn COD',exact:true}).click();await page.waitForURL(/\/orders\/\d+$/);await page.reload()
    await page.getByText(/20\.050\.000/).first().waitFor()
    const state=await snapshot(db,batch);assert.equal(state.orders.length,1);assert.equal(state.orders[0].shipping_fee,50000);assert.equal(state.orders[0].delivery_method,'EXPRESS')
    check('Hai response cũ về sau đều không ghi đè địa chỉ/phương thức mới; F5 lưu đúng phí',{orderId:state.orders[0].id,fee:50000,oldOptions:oldOptions.id,newOptions:nextOptions.id,oldPreview:old.id,newPreview:next.id})
  },
  async D04({db,batch,browsers,headed,evidence,check}){
    const input=await orderInput(batch),created=await post(batch,'a',input);status(created,200)
    const id=created.body.id,admin=batch.actors.admin.session
    status(await admin.post(`/admin/orders/${id}/confirm`),200)
    status(await batch.actors.a.session.post(`/admin/orders/${id}/pickup`),403)
    status(await admin.post(`/admin/orders/${id}/ship`,{trackingCode:'LAB-NOT-A-COURIER'}),409,'ORDER_DELIVERY_METHOD_MISMATCH')
    const page=await browsers.openActor('admin',batch,{headed})
    await page.getByPlaceholder('Tìm mã đơn (DH1041), SĐT, SKU...').fill(created.body.orderCode)
    await page.getByRole('button',{name:'Bàn giao tại cửa hàng',exact:true}).click()
    await page.getByRole('button',{name:'Đã giao máy và thu đủ COD',exact:true}).click()
    await waitFor(async()=>{const r=await admin.get('/admin/orders/'+id);return r.status===200&&r.body.status==='DELIVERED'},'Chưa hoàn tất bàn giao.')
    const result=await batch.actors.a.session.get('/orders/'+id);status(result,200);assert.equal(result.body.paymentStatus,'PAID');assert.ok(result.body.items[0].warrantyStartsOn)
    status(await admin.post(`/admin/orders/${id}/pickup`),409)
    const count=await db.query("SELECT count(*) AS count FROM public.stock_movements WHERE order_id=$1 AND kind='EXPORT'",[id]);assert.equal(count.rows[0].count,1)
    const customer=await browsers.openActor('a',batch,{headed,route:'/cart'});await customer.goto(browsers.origin+'/orders/'+id);await customer.reload();await customer.getByText('Nhận tại cửa hàng',{exact:true}).first().waitFor()
    await customer.screenshot({path:path.join(evidence,'pickup-delivered.png'),fullPage:true})
    check('Admin bàn giao qua UI; COD PAID + bảo hành + một EXPORT; khách/courier/replay bị chặn',{orderId:id,status:result.body.status,paymentStatus:result.body.paymentStatus,exports:1})
  },
}
