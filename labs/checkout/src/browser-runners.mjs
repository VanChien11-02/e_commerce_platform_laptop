import assert from 'node:assert/strict'
import path from 'node:path'
import { waitFor } from './browser.mjs'
import { mutateBatch, snapshot } from './fixtures.mjs'
const previewPath='/api/v1/checkout/preview'
const orderPath='/api/v1/checkout/orders'
async function ready(page){await waitFor(()=>page.getByRole('button',{name:'Đặt đơn COD',exact:true}).isEnabled(),'Checkout chưa có báo giá khả dụng.')}
export const browserRunners={
  async L08({db,batch,browsers,gateway,headed,evidence,check}) {
    const page=await browsers.openActor('a',batch,{headed});await page.getByLabel('Địa chỉ giao hàng',{exact:true}).fill('Địa chỉ lab — không giao hàng thật');await ready(page)
    gateway.faults.add({method:'POST',path:orderPath,kind:'drop-after'})
    gateway.faults.add({method:'GET',path:orderPath+'/by-request-key/',prefix:true,kind:'http-before',status:503})
    const start=gateway.events.at(-1)?.id||0
    await page.getByRole('button',{name:'Đặt đơn COD',exact:true}).click();await page.getByRole('button',{name:'Kiểm tra lại kết quả',exact:true}).waitFor()
    assert.equal(await page.getByRole('button',{name:'Đặt đơn COD',exact:true}).isDisabled(),true)
    const state=await snapshot(db,batch);assert.equal(state.orders.length,1)
    const events=gateway.events.filter(e=>e.id>start&&e.path===orderPath);assert.equal(events.length,1);assert.equal(events[0].outcome,'dropped-after-response');assert.equal(events[0].status,200)
    await page.screenshot({path:path.join(evidence,'lost-response.png'),fullPage:true})
    gateway.faults.clear();await page.reload();await page.waitForURL('**/orders/'+state.orders[0].id)
    assert.equal((await snapshot(db,batch)).orders.length,1)
    assert.equal(gateway.events.filter(e=>e.id>start&&e.path===orderPath).length,1)
    check('Server commit một lần; UI khóa, F5 khôi phục đúng đơn',{orderId:state.orders[0].id,postCount:1})
  },
  async L09({batch,browsers,gateway,headed,evidence,check}) {
    // Đăng nhập ở giỏ trước, để fault bắt đúng hai preview cần so sánh.
    const page=await browsers.openActor('a',batch,{headed,route:'/cart'})
    gateway.faults.add({method:'POST',path:previewPath,kind:'delay-after',delayMs:1800})
    gateway.faults.add({method:'POST',path:previewPath,kind:'delay-after',delayMs:100})
    const start=gateway.events.at(-1)?.id||0;await page.goto(browsers.origin+'/checkout')
    const first=await waitFor(()=>gateway.events.find(e=>e.id>start&&e.path===previewPath&&e.backendAt),'Chưa nhận preview đầu.')
    await page.getByRole('checkbox',{name:'Mua '+batch.variants[0].sku,exact:true}).uncheck()
    const second=await waitFor(()=>gateway.events.find(e=>e.id>first.id&&e.path===previewPath&&e.outcome==='delivered'),'Chưa nhận preview mới.')
    await ready(page);await waitFor(()=>first.outcome==='delivered','Phản hồi cũ chưa trả.')
    assert.ok(second.respondedAt<first.respondedAt);assert.equal(await page.getByRole('checkbox',{name:'Mua '+batch.variants[0].sku,exact:true}).isChecked(),false)
    assert.equal(await page.getByRole('checkbox',{name:'Mua '+batch.variants[1].sku,exact:true}).isChecked(),true)
    const aside=page.getByRole('heading',{name:'Báo giá từ cửa hàng',exact:true}).locator('..');assert.match(await aside.innerText(),/22\.000\.000/);assert.doesNotMatch(await aside.innerText(),/42\.000\.000/)
    await page.screenshot({path:path.join(evidence,'out-of-order.png'),fullPage:true})
    check('Response mới về trước; tổng và lựa chọn vẫn là RAM32',{oldEventId:first.id,newEventId:second.id,deliveredOrder:[second.id,first.id]})
  },
  async L10({db,batch,browsers,gateway,headed,evidence,check}) {
    const page=await browsers.openActor('a',batch,{headed,route:'/cart'});await waitFor(()=>page.getByRole('link',{name:'Tiến hành đặt hàng'}).count(),'Chưa tải giỏ.')
    gateway.faults.add({method:'GET',path:'/api/v1/cart',kind:'delay-after',delayMs:1000})
    const start=gateway.events.at(-1)?.id||0
    const nav=page.goto(browsers.origin+'/checkout')
    await waitFor(()=>gateway.events.find(e=>e.id>start&&e.path==='/api/v1/cart'&&e.backendAt),'Chưa giữ được GET cart cũ.')
    await mutateBatch(db,batch,{action:'quantity',variantIndex:0,value:2});await nav;await ready(page)
    const row=page.getByRole('checkbox',{name:'Mua '+batch.variants[0].sku,exact:true}).locator('..');await row.getByText(/Số lượng: 2/).waitFor()
    assert.match(await row.innerText(),/40\.000\.000/)
    await page.screenshot({path:path.join(evidence,'authoritative-quote.png'),fullPage:true})
    await page.getByLabel('Địa chỉ giao hàng',{exact:true}).fill('Địa chỉ lab — không giao hàng thật')
    await page.getByRole('button',{name:'Đặt đơn COD',exact:true}).click();await page.waitForURL(/\/orders\/\d+$/)
    const state=await snapshot(db,batch);assert.equal(state.orders.length,1);assert.equal(state.orders[0].total_due,40000000)
    const orderId=state.orders[0].id,items=await db.query('SELECT quantity,unit_price,line_total FROM public.order_items WHERE order_id=$1',[orderId])
    assert.equal(items.rows.length,1);assert.deepEqual(items.rows[0],{quantity:2,unit_price:20000000,line_total:40000000})
    assert.equal(state.cart.filter(c=>c.user_id===batch.actors.a.id).length,0)
    check('UI hiển thị quote2 máy/40 triệu; đơn lưu đúng snapshot và xóa dòng đã mua',{orderId,quantity:2,unitPrice:20000000,totalDue:40000000})
  },
  async L17({db,batch,browsers,gateway,headed,evidence,check}) {
    const page=await browsers.openActor('a',batch,{headed});await page.getByLabel('Địa chỉ giao hàng',{exact:true}).fill('Địa chỉ lab — không giao hàng thật');await ready(page)
    gateway.faults.add({method:'POST',path:orderPath,kind:'reset-after'})
    const start=gateway.events.at(-1)?.id||0
    await page.getByRole('button',{name:'Đặt đơn COD',exact:true}).click();await page.waitForURL(/\/orders\/\d+$/)
    const state=await snapshot(db,batch);assert.equal(state.orders.length,1)
    const posts=gateway.events.filter(e=>e.id>start&&e.path===orderPath);assert.ok(posts.length>=1);assert.equal(posts[0].outcome,'reset-after-response')
    assert.equal(new Set(posts.map(e=>e.summary.attempt)).size,1)
    await page.screenshot({path:path.join(evidence,'transport-retry.png'),fullPage:true})
    check('Dù TCP reset có gây retry hay không, chỉ có một đơn cho cùng key',{orderId:state.orders[0].id,observedPosts:posts.length,transportRetried:posts.length>1})
  },
}
