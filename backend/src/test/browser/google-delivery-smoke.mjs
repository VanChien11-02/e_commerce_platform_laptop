import assert from 'node:assert/strict'
import {readFile,writeFile,mkdir} from 'node:fs/promises'
import {randomUUID} from 'node:crypto'
import {createRequire} from 'node:module'
import path from 'node:path'
import {fileURLToPath} from 'node:url'
import {ApiSession} from '../../../../labs/checkout/src/api.mjs'
import {BrowserManager,waitFor} from '../../../../labs/checkout/src/browser.mjs'
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'../../../..'),require=createRequire(path.join(root,'labs/checkout/package.json')),{Client,types}=require('pg')
types.setTypeParser(20,value=>{const parsed=Number(value);assert.equal(Number.isSafeInteger(parsed),true);return parsed})
const config=JSON.parse(await readFile(process.env.TV2_GOOGLE_RUNTIME_FILE??path.join(root,'../.tools/google-browser-runtime.json'),'utf8'))
assert.match(config.schema,/^google_browser_[a-f0-9]{12}$/);assert.equal(config.origin,'http://127.0.0.3:15176')
const db=new Client({host:'127.0.0.1',port:55434,database:'laptop_store_test',user:config.dbUser,password:config.dbPassword,options:`-c search_path=${config.schema}`});await db.connect()
const manager=new BrowserManager(config.origin),browser=await manager.launch(false),images=process.env.TV2_EVIDENCE_DIR??path.join(root,'docs/tv2-google-delivery/images'),errors=[],checks=[],pages=[];await mkdir(images,{recursive:true})
const setMode=mode=>writeFile(config.modeFile,mode)
async function fixture(label){
  const session=new ApiSession(config.origin+'/api/v1'),email=`google-${randomUUID()}@example.test`,password=randomUUID(),user=await session.register(email,password,label),tag=randomUUID().replaceAll('-','').slice(0,12).toUpperCase()
  const product=(await db.query("INSERT INTO products(brand_id,name,slug) SELECT id,$1,$2 FROM brands ORDER BY id LIMIT 1 RETURNING id",['Laptop '+label,'google-ui-'+tag.toLowerCase()])).rows[0].id
  const variant=(await db.query("INSERT INTO product_variants(product_id,sku,cpu_id,ram_gb,ssd_gb,gpu_id,color,list_price,warranty_months) SELECT $1,$2,cpu_id,16,512,gpu_id,'Silver',20000000,24 FROM product_variants ORDER BY id LIMIT 1 RETURNING id",[product,'GUI_'+tag])).rows[0].id
  await db.query("INSERT INTO stock_movements(variant_id,kind,delta,reason,actor_id) VALUES ($1,'ADJUSTMENT',2,'Synthetic Google browser fixture',$2)",[variant,user.id]);assert.equal((await session.post('/cart/items',{variantId:variant,quantity:1})).status,201)
  return {...user,email,password,session,variant}
}
async function pageFor(user){
  const context=await browser.newContext({viewport:{width:1400,height:1000}}),page=await context.newPage();pages.push(page);page.on('pageerror',e=>errors.push(e.message))
  await page.goto(config.origin+'/login?redirect=%2Fcheckout');await page.locator('input[name=email]').fill(user.email);await page.locator('input[name=password]').fill(user.password);await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();await page.waitForURL(config.origin+'/checkout')
  await page.evaluate(()=>{const note=document.createElement('aside');note.textContent='KIỂM THỬ HTTP — GOOGLE GIẢ LẬP, CHƯA GỌI GOOGLE THẬT';note.setAttribute('role','note');note.style.cssText='padding:12px;background:#fff1c2;color:#713f12;font:600 14px sans-serif';document.body.prepend(note)})
  return page
}
try{
  await setMode('FAR');const a=await fixture('Google A'),page=await pageFor(a);let options=0,previews=0
  page.on('request',request=>{if(request.url().endsWith('/checkout/delivery-options'))options++;if(request.url().endsWith('/checkout/preview'))previews++})
  const address=page.getByRole('textbox',{name:/Địa chỉ giao hàng/}),check=page.getByRole('button',{name:'Kiểm tra địa chỉ',exact:true}),standard=page.getByRole('button',{name:'Giao tiêu chuẩn',exact:true}),submit=page.getByRole('button',{name:'Đặt đơn COD',exact:true})
  await address.fill('227 Nguyễn Văn Cừ, Phường Chợ Quán, TP.HCM');await page.waitForTimeout(600);assert.equal(options,0);assert.equal(previews,0);assert.equal(await submit.isDisabled(),true)
  await check.click();await waitFor(()=>standard.isEnabled(),'Chưa kiểm tra được địa chỉ.');assert.match(await standard.innerText(),/44\.000/);await page.getByText('Google Maps',{exact:true}).waitFor();await standard.click();await waitFor(()=>submit.isEnabled(),'Chưa có quote Google.');assert.equal(options,1)
  const voucher='GUV_'+randomUUID().replaceAll('-','').slice(0,10).toUpperCase()
  await db.query("INSERT INTO vouchers(code,discount_type,discount_value,min_subtotal,usage_limit,starts_at,ends_at) VALUES ($1,'FIXED',1000000,0,20,clock_timestamp()-interval '1 day',clock_timestamp()+interval '1 day')",[voucher])
  const voucherField=page.getByPlaceholder('Nhập mã voucher'),apply=page.getByRole('button',{name:'Áp dụng',exact:true})
  await voucherField.fill(voucher);await apply.click();await waitFor(()=>submit.isEnabled(),'Chưa áp voucher Google.')
  const beforeOptions=options,beforePreviews=previews;await address.fill('40 Nguyễn Văn Cừ, Phường Chợ Quán, TP.HCM');assert.equal(await submit.isDisabled(),true);await page.waitForTimeout(600);assert.equal(options,beforeOptions);assert.equal(previews,beforePreviews)
  if(await apply.isEnabled())await apply.click()
  await page.waitForTimeout(600);assert.equal(previews,beforePreviews,'Same-voucher Apply must not manually refetch an unchecked address')
  await setMode('NEAR');await check.click();await waitFor(()=>submit.isEnabled(),'Địa chỉ mới chưa có quote.');assert.match(await standard.innerText(),/23\.000/);assert.match(await standard.innerText(),/5,001/)
  await voucherField.fill('GOOGLE_NO_SUCH_VOUCHER');await apply.click()
  const retry=page.getByRole('button',{name:'Kiểm tra báo giá lại',exact:true});await retry.waitFor();const beforeRetry=previews
  await address.fill('40 Nguyễn Văn Cừ, Phường Chợ Quán, TP.HCM ');await page.waitForTimeout(600)
  if(await retry.isEnabled())await retry.click()
  await page.waitForTimeout(500);assert.equal(previews,beforeRetry,'Retry must not refetch after an edit invalidates the Google check')
  await check.click();await retry.waitFor();await voucherField.fill(voucher);await waitFor(()=>apply.isEnabled(),'Apply chưa mở sau khi kiểm tra lại.');await apply.click();await waitFor(()=>submit.isEnabled(),'Chưa lấy lại quote hợp lệ.')
  await page.screenshot({path:path.join(images,'google-options.png'),fullPage:true});await page.setViewportSize({width:390,height:844});assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);await page.screenshot({path:path.join(images,'google-mobile.png'),fullPage:true});await page.setViewportSize({width:1400,height:1000})
  const html=await page.locator('body').innerText();assert.doesNotMatch(html,/synthetic-google-contract-key|ChIJ_SYNTHETIC_ORIGIN/)
  checks.push('typing sends no options/preview; explicit check enables attributed distance/fee; edit invalidates both until checked again; mobile fits')
  await setMode('QUOTA');await submit.click();await page.waitForURL(/\/orders\/\d+$/);const id=Number(page.url().match(/orders\/(\d+)/)[1]);await page.reload();const order=await a.session.get('/orders/'+id);assert.equal(order.status,200);assert.equal(order.body.shippingFee,23000);assert.equal(order.body.delivery.provider,'GOOGLE');assert.equal(order.body.delivery.distanceMeters,null)
  const stored=(await db.query('SELECT delivery_snapshot FROM orders WHERE id=$1',[id])).rows[0].delivery_snapshot;assert.equal(stored.distanceMeters,null);assert.equal(stored.fee,23000);assert.equal((await a.session.get('/cart')).body.length,0)
  checks.push('quoted merchant fee survives provider quota at place and order F5; DB stores no Google distance or place ID')
  const b=await fixture('Google B'),quota=await pageFor(b);await quota.getByRole('textbox',{name:/Địa chỉ giao hàng/}).fill('227 Nguyễn Văn Cừ, Phường Chợ Quán, TP.HCM');await quota.getByRole('button',{name:'Kiểm tra địa chỉ',exact:true}).click();await quota.getByText(/Dịch vụ tuyến đường đang hết quota/).first().waitFor();assert.equal(await quota.getByRole('button',{name:'Giao tiêu chuẩn',exact:true}).isDisabled(),true);assert.equal(await quota.getByRole('button',{name:'Đặt đơn COD',exact:true}).isDisabled(),true);await quota.screenshot({path:path.join(images,'google-quota.png'),fullPage:true})
  await quota.getByRole('button',{name:'Nhận tại cửa hàng',exact:true}).click();await waitFor(()=>quota.getByRole('button',{name:'Đặt đơn COD',exact:true}).isEnabled(),'Pickup không hoạt động khi provider lỗi.')
  checks.push('quota gives unavailable home delivery, no zero-fee fallback; explicit pickup remains independently available')
  await setMode('PARTIAL');const c=await fixture('Google C'),partial=await pageFor(c);await partial.getByRole('textbox',{name:/Địa chỉ giao hàng/}).fill('Nguyễn Văn Cừ, Thành phố Hồ Chí Minh');await partial.getByRole('button',{name:'Kiểm tra địa chỉ',exact:true}).click();await partial.getByText(/Địa chỉ chưa đủ rõ/).first().waitFor();assert.equal(await partial.getByRole('button',{name:'Giao tiêu chuẩn',exact:true}).isDisabled(),true)
  checks.push('partial match asks for a precise address and cannot create a home-delivery quote')
  assert.deepEqual(errors,[]);await writeFile(process.env.TV2_BROWSER_RESULT_FILE??path.join(root,'../.tools/google-browser-result.json'),JSON.stringify({passed:true,liveGoogle:false,checks,orderId:id,schema:config.schema},null,2));console.log('PASS (synthetic HTTP upstream only): '+checks.join('; ')+'; no page errors.')
}catch(error){const page=pages.at(-1);if(page&&!page.isClosed()){await page.screenshot({path:path.join(root,'../.tools/google-browser-failure.png'),fullPage:true});console.error('Browser diagnostics:',JSON.stringify({url:page.url(),errors,body:(await page.locator('body').innerText()).slice(0,5000)}))}throw error}finally{await manager.close();await db.end()}
