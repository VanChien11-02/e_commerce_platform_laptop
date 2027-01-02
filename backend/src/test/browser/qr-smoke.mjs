import assert from 'node:assert/strict'
import {readFile,writeFile,mkdir} from 'node:fs/promises'
import {randomUUID} from 'node:crypto'
import {createRequire} from 'node:module'
import path from 'node:path'
import {fileURLToPath} from 'node:url'
import {ApiSession} from '../../../../labs/checkout/src/api.mjs'
import {BrowserManager,waitFor} from '../../../../labs/checkout/src/browser.mjs'
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'../../../..')
const require=createRequire(path.join(root,'labs/checkout/package.json')),{Client,types}=require('pg')
types.setTypeParser(20,value=>{const parsed=Number(value);assert.equal(Number.isSafeInteger(parsed),true);return parsed})
const config=JSON.parse(await readFile(process.env.TV2_QR_RUNTIME_FILE??path.join(root,'../.tools/qr-browser-runtime.json'),'utf8'))
assert.match(config.schema,/^qr_browser_[a-f0-9]{12}$/);assert.match(config.dbUrl,/^jdbc:postgresql:\/\/127\.0\.0\.1:55434\/laptop_store_test$/)
const db=new Client({host:'127.0.0.1',port:55434,database:'laptop_store_test',user:config.dbUser,password:config.dbPassword,options:`-c search_path=${config.schema}`})
await db.connect()
const manager=new BrowserManager(config.origin),browser=await manager.launch(false),errors=[],checks=[],images=process.env.TV2_EVIDENCE_DIR??path.join(root,'docs/tv2-checkout-qr/images')
await mkdir(images,{recursive:true})
const setTime=async(minutes)=>writeFile(config.clockFile,new Date(Date.parse(config.baseTime)+minutes*60000).toISOString())
const expectStatus=(r,status)=>assert.equal(r.status,status,JSON.stringify(r.body))
async function actor(label){const session=new ApiSession(config.origin+'/api/v1'),email=`qr-${randomUUID()}@example.test`,password=randomUUID(),user=await session.register(email,password,label);return {...user,email,password,session}}
async function fixture(label){
  const user=await actor(label),tag=randomUUID().replaceAll('-','').slice(0,12).toUpperCase()
  const product=await db.query("INSERT INTO products(brand_id,name,slug) SELECT id,$1,$2 FROM brands ORDER BY id LIMIT 1 RETURNING id",['Laptop QR '+label,'qr-ui-'+tag.toLowerCase()])
  const sku=await db.query("INSERT INTO product_variants(product_id,sku,cpu_id,ram_gb,ssd_gb,gpu_id,color,list_price,warranty_months) SELECT $1,$2,cpu_id,32,512,gpu_id,'Silver',20000000,24 FROM product_variants ORDER BY id LIMIT 1 RETURNING id",[product.rows[0].id,'QRUI_'+tag])
  const variant=sku.rows[0].id
  await db.query("INSERT INTO stock_movements(variant_id,kind,delta,reason,actor_id) VALUES ($1,'ADJUSTMENT',1,'QR browser acceptance',$2)",[variant,user.id])
  expectStatus(await user.session.post('/cart/items',{variantId:variant,quantity:1}),201)
  return {...user,variant}
}
async function pageFor(user,route='/checkout'){
  const context=await browser.newContext({viewport:{width:1400,height:1000}}),page=await context.newPage();page.on('pageerror',e=>errors.push(e.message))
  await page.goto(config.origin+'/login?redirect='+encodeURIComponent(route));await page.locator('input[name=email]').fill(user.email);await page.locator('input[name=password]').fill(user.password);await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();await page.waitForURL(config.origin+route);return page
}
async function chooseQr(page){await page.getByRole('button',{name:'Nhận tại cửa hàng',exact:true}).click();await waitFor(()=>page.getByRole('button',{name:'Đặt đơn COD',exact:true}).isEnabled(),'Chưa có quote COD.');const qr=page.getByRole('button',{name:'Chuyển khoản QR',exact:true});await waitFor(()=>qr.isEnabled(),'QR chưa được bật trong giờ.');await qr.click();await waitFor(()=>page.getByRole('button',{name:'Đặt đơn QR',exact:true}).isEnabled(),'Chưa đặt được QR.')}
async function paymentDetail(user,id){const r=await user.session.get(`/orders/${id}/payment`);expectStatus(r,200);return r.body}
async function submit(page){await page.getByRole('button',{name:'Đặt đơn QR',exact:true}).click();await page.waitForURL(/\/orders\/\d+\/payment$/);await page.getByText('Mô phỏng đồ án — QR minh họa, không dùng chuyển tiền thật.',{exact:true}).waitFor({timeout:8000}).catch(async error=>{await page.screenshot({path:path.join(root,'../.tools/qr-browser-failure.png'),fullPage:true});throw new Error(error.message+'\n'+await page.locator('body').innerText())});return Number(page.url().match(/orders\/(\d+)/)[1])}
try{
  await setTime(0)
  const boundaryUser=await fixture('Khách kiểm tra mốc hạn'),boundaryPage=await pageFor(boundaryUser)
  await chooseQr(boundaryPage);const boundaryId=await submit(boundaryPage),boundary=await paymentDetail(boundaryUser,boundaryId)
  const paymentUrl=`/api/v1/orders/${boundaryId}/payment`,refresh=boundaryPage.getByRole('button',{name:'Cập nhật trạng thái',exact:true})
  let reads=0;boundaryPage.on('request',r=>{if(r.method()==='GET'&&r.url().endsWith(paymentUrl))reads++})
  async function nearDeadline(deadline){
    await setTime((Date.parse(deadline)-Date.parse(config.baseTime)-1200)/60000)
    const response=boundaryPage.waitForResponse(r=>r.request().method()==='GET'&&r.url().endsWith(paymentUrl))
    await refresh.click();await response;await waitFor(()=>refresh.isEnabled(),'Đang đọc mốc hạn từ server.')
  }
  await nearDeadline(boundary.payBy)
  let failNext=true
  await boundaryPage.route('**'+paymentUrl,route=>{if(failNext){failNext=false;return route.fulfill({status:503,contentType:'application/json',body:'{"message":"Deadline acceptance temporary unavailable"}'})}return route.continue()})
  const beforePay=reads
  await boundaryPage.waitForResponse(r=>r.url().endsWith(paymentUrl)&&r.status()===503,{timeout:2500})
  await boundaryPage.getByText(/Chưa cập nhật được trạng thái/).waitFor();assert.equal(reads,beforePay+1)
  await boundaryPage.waitForTimeout(900);assert.equal(reads,beforePay+1,'Failed deadline refresh must not retry every tick')
  assert.equal(await boundaryPage.getByRole('button',{name:'Tôi đã chuyển khoản',exact:true}).count(),0)
  await boundaryPage.unroute('**'+paymentUrl);await nearDeadline(boundary.holdUntil)
  const beforeHold=reads
  await boundaryPage.waitForResponse(r=>r.request().method()==='GET'&&r.url().endsWith(paymentUrl)&&r.status()===200,{timeout:2500})
  await boundaryPage.getByRole('heading',{name:'Đơn đã kết thúc hoặc hết hạn giữ hàng',exact:true}).waitFor()
  await boundaryPage.waitForTimeout(900);assert.equal(reads,beforeHold+1,'An expired server response must not cause a refetch loop')
  const boundaryAfter=await paymentDetail(boundaryUser,boundaryId);assert.equal(boundaryAfter.payBy,boundary.payBy);assert.equal(boundaryAfter.holdUntil,boundary.holdUntil)
  await boundaryPage.screenshot({path:path.join(images,'qr-deadline-refresh.png'),fullPage:true})
  checks.push('payBy/holdUntil trigger one immediate status read before ordinary polling; failed reads do not loop; server deadlines stay fixed')
  await boundaryPage.context().close();await setTime(0)
  const admin=await actor('QR Admin');await db.query("UPDATE users SET role='ADMIN' WHERE id=$1",[admin.id])
  const a=await fixture('Khách QR A'),page=await pageFor(a);let posts=0;page.on('request',r=>{if(r.method()==='POST'&&r.url().endsWith('/checkout/orders'))posts++})
  await chooseQr(page)
  const voucher='QRUI_'+randomUUID().replaceAll('-','').slice(0,10).toUpperCase()
  await db.query("INSERT INTO vouchers(code,discount_type,discount_value,min_subtotal,usage_limit,usage_limit_per_user,starts_at,ends_at) VALUES ($1,'FIXED',1000000,10000000,5,1,clock_timestamp()-interval '1 day',clock_timestamp()+interval '7 days')",[voucher])
  await page.getByPlaceholder('Nhập mã voucher').fill(voucher);await page.getByRole('button',{name:'Áp dụng',exact:true}).click();await waitFor(()=>page.getByRole('button',{name:'Đặt đơn QR',exact:true}).isEnabled(),'Chưa áp voucher QR.')
  const id=await submit(page),original=await paymentDetail(a,id);assert.equal(original.totalDue,19000000);assert.equal(original.qrVisible,true)
  await page.getByRole('region',{name:'Đối chiếu và hoàn tiền',exact:true}).waitFor({timeout:2500})
  assert.equal((await db.query('SELECT available_qty FROM sku_inventory WHERE variant_id=$1',[a.variant])).rows[0].available_qty,0)
  assert.equal((await a.session.get('/cart')).body.length,0)
  await page.reload();await page.getByText('Mô phỏng đồ án — QR minh họa, không dùng chuyển tiền thật.',{exact:true}).waitFor();assert.equal(posts,1)
  assert.equal((await paymentDetail(a,id)).holdUntil,original.holdUntil)
  await page.screenshot({path:path.join(images,'qr-payment.png'),fullPage:true})
  await page.setViewportSize({width:390,height:844});assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);await page.screenshot({path:path.join(images,'qr-mobile.png'),fullPage:true});await page.setViewportSize({width:1400,height:1000})
  checks.push('QR choice -> voucher -> reserved stock -> real payment DTO; F5 preserves one order and deadlines; mobile fits')
  await page.route('**/api/v1/orders/*/payment',route=>route.fulfill({status:503,contentType:'application/json',body:'{"message":"Acceptance temporary unavailable"}'}))
  await page.getByRole('button',{name:'Cập nhật trạng thái',exact:true}).click();await page.getByText(/Chưa cập nhật được trạng thái/).waitFor();assert.equal(await page.getByRole('button',{name:'Tôi đã chuyển khoản',exact:true}).count(),0)
  await page.unroute('**/api/v1/orders/*/payment');await page.getByRole('button',{name:'Cập nhật trạng thái',exact:true}).click();await page.getByRole('button',{name:'Tôi đã chuyển khoản',exact:true}).waitFor()
  await page.getByRole('button',{name:'Tôi đã chuyển khoản',exact:true}).click();await page.getByRole('heading',{name:'Đang chờ cửa hàng đối chiếu',exact:true}).waitFor()
  const reported=await paymentDetail(a,id);assert.equal(reported.qrVisible,false);assert.equal(reported.payBy,original.payBy);assert.equal(reported.holdUntil,original.holdUntil);assert.notEqual(reported.paymentStatus,'PAID')
  expectStatus(await a.session.post(`/orders/${id}/payment/report`),200);await page.reload();await page.getByRole('heading',{name:'Đang chờ cửa hàng đối chiếu',exact:true}).waitFor();await page.screenshot({path:path.join(images,'qr-reported.png'),fullPage:true})
  checks.push('failed refresh hides payment actions; report/repeat/F5 never confirm payment or extend deadlines')
  const tx=await admin.session.post('/admin/payments/transactions',{receivingAccount:original.bankInfo.receivingAccount,bankReference:randomUUID(),amount:original.totalDue,creditedAt:original.serverNow,content:original.transferCode});expectStatus(tx,201)
  const verified=await admin.session.post(`/admin/payments/orders/${id}/verify`,{transactionIds:[tx.body.id]});expectStatus(verified,200);assert.equal(verified.body.paymentStatus,'PAID')
  await page.getByRole('heading',{name:'Đã xác nhận thanh toán QR',exact:true}).waitFor({timeout:15000})
  assert.match(await page.getByRole('region',{name:'Đối chiếu và hoàn tiền',exact:true}).innerText(),/19\.000\.000/)
  const adminPage=await pageFor(admin,'/admin/orders');await adminPage.getByPlaceholder('Tìm mã đơn (DH1041), SĐT, SKU...').fill(original.orderCode);await adminPage.getByRole('button',{name:'Bàn giao tại cửa hàng',exact:true}).click();await adminPage.getByText('Đơn đã thanh toán QR. Xác nhận khách đã nhận đủ máy; không thu thêm tiền.',{exact:true}).waitFor();await adminPage.getByRole('button',{name:'Đã giao máy, không thu thêm',exact:true}).click()
  await waitFor(async()=>{const r=await a.session.get('/orders/'+id);return r.body.status==='DELIVERED'},'Chưa giao QR pickup.')
  const delivered=(await a.session.get('/orders/'+id)).body;assert.equal(delivered.paymentStatus,'PAID');assert.ok(delivered.items[0].warrantyStartsOn);assert.equal((await db.query("SELECT count(*)::int AS n FROM stock_movements WHERE order_id=$1 AND kind='EXPORT'",[id])).rows[0].n,1)
  await page.goto(config.origin+'/orders/'+id);await page.getByText(/Đã giao/).first().waitFor();await page.screenshot({path:path.join(images,'qr-pickup.png'),fullPage:true})
  checks.push('existing TV4 record+verify APIs update customer status; admin UI pickup exports once without collecting COD')
  const adminPayments=await pageFor(admin,'/admin/payments');await adminPayments.getByRole('heading',{name:'Đối soát QR & Hoàn tiền thủ công',exact:true}).waitFor()
  await adminPayments.screenshot({path:path.join(images,'qr-admin-integration.png'),fullPage:true});await adminPayments.context().close()
  const b=await fixture('Khách QR B');expectStatus(await b.session.get(`/orders/${id}/payment`),403)
  await setTime(630) //20:30 VN
  const outside=await pageFor(b);await outside.getByRole('button',{name:'Nhận tại cửa hàng',exact:true}).click();await waitFor(()=>outside.getByRole('button',{name:'Đặt đơn COD',exact:true}).isEnabled(),'COD ngoài giờ chưa sẵn sàng.');assert.equal(await outside.getByRole('button',{name:'Chuyển khoản QR',exact:true}).isDisabled(),true);await outside.screenshot({path:path.join(images,'qr-outside-hours.png'),fullPage:true})
  checks.push('other owner rejected; 20:30 VN disables QR while COD remains available')
  await setTime(0)
  const c=await fixture('Khách QR C'),expiring=await pageFor(c);await chooseQr(expiring);const expiryId=await submit(expiring)
  await setTime(15.05);await expiring.getByRole('heading',{name:'Đang chờ cửa hàng đối chiếu',exact:true}).waitFor({timeout:15000});assert.equal(await expiring.getByRole('button',{name:'Tôi đã chuyển khoản',exact:true}).count(),0)
  await setTime(30.05);expectStatus(await admin.session.post('/admin/payments/expire-overdue'),200);await expiring.getByRole('heading',{name:'Đơn đã kết thúc hoặc hết hạn giữ hàng',exact:true}).waitFor({timeout:15000});assert.equal((await paymentDetail(c,expiryId)).status,'CANCELLED');await expiring.screenshot({path:path.join(images,'qr-expired.png'),fullPage:true})
  checks.push('server payBy hides invitation; hold expiry cancels and releases reservation')
  await setTime(0)
  const d=await fixture('Khách QR D'),recovery=await pageFor(d);await chooseQr(recovery)
  await recovery.route('**/api/v1/checkout/orders',async route=>{await route.fetch();await route.abort('failed')})
  const recoveredId=await submit(recovery);assert.equal((await db.query('SELECT count(*)::int AS n FROM orders WHERE user_id=$1',[d.id])).rows[0].n,1);assert.equal((await paymentDetail(d,recoveredId)).paymentMethod,'QR')
  checks.push('lost POST response recovers same QR order/payment route without creating another order')
  assert.deepEqual(errors,[])
  await writeFile(process.env.TV2_BROWSER_RESULT_FILE??path.join(root,'../.tools/qr-browser-result.json'),JSON.stringify({passed:true,checks,orders:{paidPickup:id,expired:expiryId,recovered:recoveredId},schema:config.schema},null,2))
  console.log('PASS: '+checks.join('; ')+'; no page errors.')
}finally{await manager.close();await db.end()}
