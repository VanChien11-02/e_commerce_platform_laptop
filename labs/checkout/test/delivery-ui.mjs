import assert from 'node:assert/strict'
import {readFile,mkdir,writeFile} from 'node:fs/promises'
import path from 'node:path'
import {BrowserManager,waitFor} from '../src/browser.mjs'
import {origin,runtimeRoot,repoRoot} from '../src/config.mjs'
const config=JSON.parse(await readFile(path.join(runtimeRoot,'config.json'),'utf8'))
const control=async(route,data)=>{
  const r=await fetch(origin+'/__lab/api/'+route,{method:data===undefined?'GET':'POST',headers:{Origin:origin,'X-Lab-Control':config.controlToken,'content-type':'application/json'},body:data===undefined?undefined:JSON.stringify(data)})
  assert.equal(r.ok,true);return r.json()
}
await waitFor(async()=>{const s=await control('state');return s.ready&&!s.busy},'Lab chưa rảnh.',60000)
await control('prepare',{caseId:'G01'})
const batch=JSON.parse(await readFile(path.join(runtimeRoot,'active-batch.json'),'utf8')),manager=new BrowserManager(origin,config.browserExecutable)
const images=path.join(repoRoot,'docs/tv2-delivery/images');await mkdir(images,{recursive:true})
try{
  const page=await manager.openActor('a',batch,{headed:false}),errors=[];page.on('pageerror',e=>errors.push(e.message))
  assert.equal(await page.getByRole('button',{name:'Đặt đơn COD',exact:true}).isDisabled(),true)
  const select=page.getByRole('combobox',{name:/Địa chỉ mẫu \(lab\)/})
  await select.selectOption('Điểm lab B — TP.HCM')
  const express=page.getByRole('button',{name:'Giao nhanh',exact:true});await waitFor(()=>express.isEnabled(),'Không có lựa chọn giao nhanh.')
  await express.click();await waitFor(()=>page.getByRole('button',{name:'Đặt đơn COD',exact:true}).isEnabled(),'Không có quote.')
  assert.match(await express.innerText(),/85\.000/)
  await page.screenshot({path:path.join(images,'checkout-delivery.png'),fullPage:true})
  await page.setViewportSize({width:390,height:844});assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true)
  await page.screenshot({path:path.join(images,'checkout-mobile.png'),fullPage:true});await page.setViewportSize({width:1400,height:960})
  await select.selectOption('Điểm lab quota');await page.getByText('Dịch vụ tuyến đường hết quota; chưa thể tính phí.',{exact:true}).first().waitFor()
  assert.equal(await express.isDisabled(),true)
  assert.equal(await page.getByRole('button',{name:'Đặt đơn COD',exact:true}).isDisabled(),true)
  await page.screenshot({path:path.join(images,'delivery-unavailable.png'),fullPage:true})
  assert.deepEqual(errors,[])
  await writeFile(path.join(runtimeRoot,'delivery-ui.json'),JSON.stringify({passed:true,checks:['explicit-selection','express-85000','mobile-no-overflow','quota-disables-submit','no-page-errors']},null,2))
  console.log('PASS: explicit delivery, authoritative quote, mobile, quota fallback blocked, no page errors.')
}finally{await manager.close()}
