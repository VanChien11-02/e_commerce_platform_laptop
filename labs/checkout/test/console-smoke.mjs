import assert from 'node:assert/strict'
import { readFile,mkdir,writeFile } from 'node:fs/promises'
import path from 'node:path'
import { BrowserManager,waitFor } from '../src/browser.mjs'
import { origin,runtimeRoot,repoRoot } from '../src/config.mjs'
const config=JSON.parse(await readFile(path.join(runtimeRoot,'config.json'),'utf8'))
const control=async(route,data)=>{
  const response=await fetch(origin+'/__lab/api/'+route,{method:data===undefined?'GET':'POST',headers:{Origin:origin,'X-Lab-Control':config.controlToken,'content-type':'application/json'},body:data===undefined?undefined:JSON.stringify(data)})
  assert.equal(response.ok,true);return response.json()
}
await waitFor(async()=>{const state=await control('state');return state.ready&&!state.busy},'Lab chưa rảnh.',60000)
const images=path.join(repoRoot,'docs/tv2-checkout-lab/images');await mkdir(images,{recursive:true})
const manager=new BrowserManager(origin,config.browserExecutable),browser=await manager.launch(false),page=await browser.newPage({viewport:{width:1440,height:1040}}),errors=[]
page.on('pageerror',error=>errors.push(error.message))
try {
  await page.goto(origin+'/__lab/');await page.getByRole('heading',{name:'Checkout Lab',exact:true}).waitFor();await page.getByText('● Lab sẵn sàng',{exact:true}).waitFor()
  assert.equal(await page.locator('.case-option').count(),23)
  await page.locator('[data-id=L03]').click();await page.locator('#prepare').click();await waitFor(async()=>{const state=await control('state');return !state.busy&&state.batch.caseId==='L03'},'Nạp case thất bại.')
  await page.locator('#price').fill('21500000');await page.locator('#set-price').click();await waitFor(async()=>{const state=await control('state');return state.snapshot.stock[0].unit_price===21500000},'Thay giá không có hiệu lực.')
  await page.locator('[data-tab=shipping]').click();await page.locator('#route-fixture').selectOption('quota');await page.getByText(/Fixture: QUOTA_EXCEEDED/).waitFor()
  assert.equal(await page.locator('.delivery-option.unavailable').count(),2)
  await page.locator('#distance').fill('5001');await page.locator('#calculate').click();await page.locator('.delivery-option').filter({hasText:'Giao tiêu chuẩn'}).getByText('23.000 đ',{exact:true}).waitFor()
  await page.screenshot({path:path.join(images,'shipping-fixtures.png'),fullPage:true})
  await page.locator('[data-id=L09]').click();await page.locator('#headed').uncheck();await page.locator('#run').click()
  await waitFor(async()=>{const state=await control('state');return !state.busy&&state.results[0]?.caseId==='L09'?state:null},'L09 UI runner chưa hoàn tất.',60000)
  await page.locator('[data-tab=result]').click();await page.getByText('ĐẠT',{exact:true}).waitFor();await page.screenshot({path:path.join(images,'lab-overview.png'),fullPage:true})
  await page.locator('[data-tab=timeline]').click();await page.locator('svg.waterfall').waitFor();assert.ok(await page.locator('.chart-delay').count()>0)
  await page.screenshot({path:path.join(images,'lab-timeline.png'),fullPage:true})
  await page.setViewportSize({width:390,height:844});assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true)
  await page.screenshot({path:path.join(images,'lab-mobile.png'),fullPage:true});await page.setViewportSize({width:1440,height:1040})
  const open=await control('open',{actor:'a'});assert.equal(open.headed,true,'Mở khách sau smoke headless phải tạo cửa sổ nhìn thấy được.')
  const second=await control('open',{actor:'b'});assert.equal(second.headed,true)
  assert.deepEqual(errors,[])
  const result={passed:true,checks:['console-load-23-cases','prepare-isolated-batch','manual-price-mutation','provider-quota-fixture-no-fake-zero','fee-rounding-5001m','run-L09-from-console','waterfall-delay-rendered','mobile-no-overflow','open-headed-A-and-B-after-headless-run','no-page-errors']}
  await writeFile(path.join(runtimeRoot,'console-smoke.json'),JSON.stringify(result,null,2));console.log('PASS: console prepare/mutate, shipping fixtures, L09, waterfall/mobile and visible A/B windows; no page errors.')
}finally{await manager.close()}
