import assert from 'node:assert/strict'
import {readFile,writeFile,mkdir} from 'node:fs/promises'
import {randomUUID} from 'node:crypto'
import {createRequire} from 'node:module'
import path from 'node:path'
import {fileURLToPath} from 'node:url'
import {ApiSession} from '../../../../labs/checkout/src/api.mjs'
import {BrowserManager,waitFor} from '../../../../labs/checkout/src/browser.mjs'
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'../../../..'),require=createRequire(path.join(root,'labs/checkout/package.json')),{Client,types}=require('pg')
types.setTypeParser(20,value=>{const result=Number(value);assert.ok(Number.isSafeInteger(result));return result})
const config=JSON.parse(await readFile(process.env.TV2_QR_RUNTIME_FILE??path.join(root,'../.tools/qr-browser-runtime.json'),'utf8'))
assert.match(config.schema,/^qr_browser_[a-f0-9]{12}$/);assert.equal(config.dbUrl,'jdbc:postgresql://127.0.0.1:55434/laptop_store_test');assert.equal(config.origin,'http://127.0.0.3:15176')
const db=new Client({host:'127.0.0.1',port:55434,database:'laptop_store_test',user:config.dbUser,password:config.dbPassword,options:`-c search_path=${config.schema}`})
await db.connect();await writeFile(config.clockFile,config.baseTime)
const manager=new BrowserManager(config.origin),browser=await manager.launch(false),images=process.env.TV2_EVIDENCE_DIR??path.join(root,'docs/tv2-handoff/images'),checks=[],errors=[]
await mkdir(images,{recursive:true})
const expectStatus=(response,status)=>assert.equal(response.status,status,response.body?.code)
async function actor(label){const session=new ApiSession(config.origin+'/api/v1'),email=`handoff-${randomUUID()}@example.test`,password=randomUUID(),user=await session.register(email,password,label);return {...user,email,password,session}}
try{
  const admin=await actor('Admin nghiệm thu'),customer=await actor('Khách nghiệm thu A'),other=await actor('Khách nghiệm thu B')
  await db.query("UPDATE users SET role='ADMIN' WHERE id=$1",[admin.id]);await db.query("UPDATE product_variants SET list_price=17900000,sale_price=NULL WHERE sku='A15-32'")
  const catalog=await customer.session.get('/products/dell-a15-gen13');expectStatus(catalog,200)
  const a32=catalog.body.variants.find(v=>v.sku==='A15-32'),a16t=catalog.body.variants.find(v=>v.sku==='A15-16T');assert.ok(a32&&a16t)
  const suppliers=await admin.session.get('/admin/suppliers');expectStatus(suppliers,200)
  expectStatus(await admin.session.post('/admin/inventory/imports',{supplierId:suppliers.body[0].id,referenceCode:'TV2_'+randomUUID().replaceAll('-',''),lines:[a32,a16t].map(v=>({variantId:v.id,quantity:5,unitCost:10000000}))}),201)
  const voucher='TV2_'+randomUUID().replaceAll('-','').slice(0,10).toUpperCase()
  expectStatus(await admin.session.post('/admin/vouchers',{code:voucher,discountType:'FIXED',discountValue:300000,maxDiscount:null,minOrderSubtotal:15000000,usageLimit:10,usageLimitPerUser:2,startsAt:new Date(Date.now()-86400000).toISOString(),endsAt:new Date(Date.now()+7*86400000).toISOString(),active:true}),201)
  const context=await browser.newContext({viewport:{width:1400,height:1000}}),page=await context.newPage();page.on('pageerror',e=>errors.push(e.message))
  await page.goto(config.origin+'/login?redirect=%2Fcart');await page.locator('input[name=email]').fill(customer.email);await page.locator('input[name=password]').fill(customer.password);await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();await page.waitForURL(config.origin+'/cart')
  await page.goto(config.origin+'/products/dell-a15-gen13?sku=A15-32');await page.getByRole('heading',{name:/^Dell A15 Gen 13 — 32 GB/}).waitFor()
  assert.equal(await page.getByRole('button',{name:'Thêm vào giỏ',exact:true}).count(),0)
  assert.equal((await customer.session.get('/cart')).body.length,0)
  await page.getByRole('link',{name:'Chọn laptop trong giỏ',exact:true}).click();await page.waitForURL(config.origin+'/cart')
  for(const variant of [a32,a16t]){
    await page.getByRole('button',{name:'Thêm laptop',exact:true}).click();await page.getByLabel('Mẫu laptop',{exact:true}).selectOption('dell-a15-gen13')
    await page.locator('#cart-variant option').filter({hasText:variant.sku+' ·'}).waitFor({state:'attached'});await page.getByLabel('Cấu hình',{exact:true}).selectOption(String(variant.id));await page.getByRole('button',{name:'Thêm vào giỏ',exact:true}).click();await page.getByRole('heading',{name:'Thêm laptop vào giỏ',exact:true}).waitFor({state:'hidden'})
  }
  await page.reload();await page.getByRole('button',{name:'Tăng số lượng A15-32',exact:true}).waitFor();await page.screenshot({path:path.join(images,'cart-a32-desktop.png'),fullPage:true})
  let cart=await customer.session.get('/cart');expectStatus(cart,200);assert.deepEqual(cart.body.map(v=>v.sku),['A15-32','A15-16T']);const line=cart.body[0]
  assert.equal(line.variantId,a32.id);assert.match(line.configuration,/32 GB RAM/);assert.equal((await other.session.get('/cart')).body.length,0)
  expectStatus(await other.session.call('PATCH','/cart/items/'+line.id,{quantity:2}),404);expectStatus(await admin.session.post('/checkout/preview',{cartItemIds:[line.id],deliveryMethod:'PICKUP',shippingAddress:'227 Nguyễn Văn Cừ, TP.HCM'}),403)
  checks.push('UI real catalog picker adds A15-32 and distinguishes A15-16T; F5 persists SKU; owner and role boundaries hold')
  await page.getByRole('button',{name:'Tiến hành đặt hàng',exact:true}).click();await page.waitForURL(config.origin+'/checkout');await page.getByRole('checkbox',{name:'Mua A15-16T',exact:true}).uncheck()
  const settings=await customer.session.get('/checkout/delivery-settings');expectStatus(settings,200);const destination=settings.body.destinations.find(v=>v.code==='OVER_5KM').address
  await page.getByLabel(/^Địa chỉ mẫu/).selectOption(destination);await waitFor(()=>page.getByRole('button',{name:'Giao tiêu chuẩn',exact:true}).isEnabled(),'Chưa có tuyến tiêu chuẩn.');await page.getByRole('button',{name:'Giao tiêu chuẩn',exact:true}).click()
  await page.getByPlaceholder('Nhập mã voucher').fill(voucher);await waitFor(()=>page.getByRole('button',{name:'Áp dụng',exact:true}).isEnabled(),'Chưa sẵn sàng áp voucher.');await page.getByRole('button',{name:'Áp dụng',exact:true}).click();await waitFor(()=>page.getByRole('button',{name:'Đặt đơn COD',exact:true}).isEnabled(),'Chưa có báo giá COD.')
  assert.match(await page.locator('body').innerText(),/17\.623\.000/);await page.screenshot({path:path.join(images,'checkout-a32-desktop.png'),fullPage:true})
  await page.setViewportSize({width:390,height:844});assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);await page.screenshot({path:path.join(images,'checkout-a32-mobile.png'),fullPage:true});await page.setViewportSize({width:1400,height:1000})
  await db.query('UPDATE product_variants SET list_price=18900000 WHERE id=$1',[a32.id]);let orderPosts=0;page.on('request',r=>{if(r.method()==='POST'&&r.url().endsWith('/checkout/orders'))orderPosts++})
  await page.getByRole('button',{name:'Đặt đơn COD',exact:true}).click();await page.getByRole('button',{name:'Đồng ý thông tin mới',exact:true}).waitFor();await waitFor(()=>page.getByRole('button',{name:'Đồng ý thông tin mới',exact:true}).isEnabled(),'Chưa tính lại giá sau409.')
  assert.equal(await page.getByRole('button',{name:'Đặt đơn COD',exact:true}).isDisabled(),true);assert.equal((await db.query('SELECT count(*)::int AS n FROM orders WHERE user_id=$1',[customer.id])).rows[0].n,0);assert.equal((await customer.session.get('/cart')).body.length,2)
  await page.screenshot({path:path.join(images,'checkout-price-consent.png'),fullPage:true});await page.getByRole('button',{name:'Đồng ý thông tin mới',exact:true}).click()
  const placed=page.waitForResponse(r=>r.request().method()==='POST'&&r.url().endsWith('/checkout/orders')&&r.status()===200);await page.getByRole('button',{name:'Đặt đơn COD',exact:true}).click();const order=await(await placed).json();await page.waitForURL(config.origin+'/orders/'+order.id)
  assert.equal(order.totalDue,18623000);assert.equal(order.items[0].sku,'A15-32');assert.equal(order.shippingFee,23000);assert.equal(orderPosts,2)
  const remaining=await customer.session.get('/cart');assert.equal(remaining.body.length,1);assert.equal(remaining.body[0].variantId,a16t.id)
  await page.reload();await page.getByText(order.orderCode,{exact:false}).first().waitFor();await page.screenshot({path:path.join(images,'order-a32-cod.png'),fullPage:true})
  checks.push('A32 fixed voucher plus5001m shipping totals17623000; stale price409 keeps cart; explicit consent creates one18623000COD snapshot and removes only selected line; mobile fits')
  assert.deepEqual(errors,[]);await writeFile(process.env.TV2_BROWSER_RESULT_FILE??path.join(root,'../.tools/handoff-browser-result.json'),JSON.stringify({passed:true,checks,schema:config.schema,orderId:order.id},null,2));console.log('PASS: '+checks.join('; ')+'; no page errors.')
}finally{await manager.close();await db.end()}
