import assert from 'node:assert/strict'
import path from 'node:path'
import { randomUUID } from 'node:crypto'
import { mkdir, writeFile } from 'node:fs/promises'
import { prepareBatch, publicBatch, mutateBatch, snapshot } from './fixtures.mjs'
import { scenarios, requireRunnable } from './scenarios.mjs'
import { apiRunners as baselineApiRunners } from './api-runners.mjs'
import { browserRunners as baselineBrowserRunners } from './browser-runners.mjs'
import { deliveryApiRunners, deliveryBrowserRunners } from './delivery-runners.mjs'
import { routeFixtures, sampleDeliveryOptions } from './shipping-fixtures.mjs'
import { runtimeRoot } from './config.mjs'
const apiRunners={...baselineApiRunners,...deliveryApiRunners},browserRunners={...baselineBrowserRunners,...deliveryBrowserRunners}
export class LabService {
  constructor({db,browsers,origin,evidenceRoot=path.join(runtimeRoot,'evidence')}){this.db=db;this.browsers=browsers;this.origin=origin;this.evidenceRoot=evidenceRoot;this.batch=null;this.busy=null;this.job=null;this.results=[];this.gateway=null;this.initializing=true;this.lastError=null}
  idle(){if(this.busy||this.initializing)throw new Error('LAB_BUSY')}
  sanitize(message) {
    let text=String(message).replace(/\u001b\[[0-9;]*m/g,'')
    for(const actor of Object.values(this.batch?.actors||{}))for(const secret of [actor.password,actor.session?.accessToken,...(actor.session?.cookies?.values()||[])])if(secret)text=text.replaceAll(secret,'[redacted]')
    return text.slice(0,600)
  }
  async seed(caseId) {
    await this.browsers.close();this.gateway.faults.clear()
    this.batch=await prepareBatch(this.db,this.origin+'/api/v1',caseId)
    await writeFile(path.join(runtimeRoot,'active-batch.json'),JSON.stringify({...publicBatch(this.batch),actors:Object.fromEntries(Object.entries(this.batch.actors).map(([name,a])=>[name,{id:a.id,email:a.email,password:a.password}]))},null,2),{mode:0o600})
    return this.batch
  }
  async prepare(caseId) {
    this.idle();requireRunnable(caseId);this.busy='Đang nạp '+caseId;this.lastError=null
    try {await this.seed(caseId);return publicBatch(this.batch)}finally{this.busy=null}
  }
  async run(caseId,headed) {
    this.idle();requireRunnable(caseId);this.busy='Đang chạy '+caseId;this.lastError=null
    this.job=this.execute(caseId,headed).finally(()=>{this.busy=null;this.job=null})
    return {started:true,caseId}
  }
  async execute(caseId,headed) {
    const result={caseId,title:requireRunnable(caseId).title,expected:requireRunnable(caseId).expected,status:'running',startedAt:new Date().toISOString(),checks:[],evidenceDirectory:`${caseId}-${randomUUID().slice(0,8)}`}
    const evidence=path.join(this.evidenceRoot,result.evidenceDirectory),start=this.gateway.events.at(-1)?.id||0
    this.results.unshift(result);this.results=this.results.slice(0,32)
    try {
      await mkdir(evidence,{recursive:true})
      const batch=await this.seed(caseId);result.batchId=batch.id
      result.before=await snapshot(this.db,batch)
      const runner=apiRunners[caseId]||browserRunners[caseId];assert.equal(typeof runner,'function','Runner chưa được triển khai.')
      if(headed&&!browserRunners[caseId]){await this.browsers.openActor('a',batch,{headed});await this.browsers.openActor('b',batch,{headed})}
      const check=(label,actual={})=>result.checks.push({label,actual,passed:true})
      await runner({db:this.db,batch,browsers:this.browsers,gateway:this.gateway,headed,evidence,check})
      result.after=await snapshot(this.db,batch)
      if(headed&&!browserRunners[caseId])for(const name of ['a','b']){
        const page=this.browsers.pages.get(name),order=result.after.orders.find(o=>o.user_id===batch.actors[name].id)
        if(page&&!page.isClosed())await page.goto(this.origin+(order?`/orders/${order.id}`:'/cart'))
      }
      result.status='passed';result.finishedAt=new Date().toISOString()
    }catch(error){result.status='failed';result.error=this.sanitize(error.message);result.finishedAt=new Date().toISOString();this.lastError=result.error
      try{result.after=await snapshot(this.db,this.batch)}catch{/* Giữ nguyên lỗi đầu tiên. */}
    }finally{
      this.gateway.faults.clear();result.timeline=this.gateway.events.filter(e=>e.id>start).map(e=>({...e}))
      await mkdir(evidence,{recursive:true});await writeFile(path.join(evidence,'result.json'),JSON.stringify(result,null,2))
    }
    return result
  }
  async state() {
    return {ready:!this.initializing,busy:this.busy,lastError:this.lastError,batch:publicBatch(this.batch),scenarios,results:this.results,events:this.gateway.events.slice(-200),faults:this.gateway.faults.snapshot(),
      snapshot:this.batch?await snapshot(this.db,this.batch):null,routeFixtures,google:{configured:false,label:'Tuyến đường mô phỏng; backend chốt và lưu phí vào đơn'},origin:this.origin}
  }
  async control({path:route,method,body}) {
    if(route==='state'&&method==='GET')return this.state()
    if(method!=='POST')throw new Error('INVALID_CONTROL')
    if(route==='shipping')return {provider:'FIXTURE',appliedToCheckout:false,options:sampleDeliveryOptions(body.distanceMeters??null)}
    if(route==='run')return this.run(body.caseId,body.headed!==false)
    if(route==='prepare')return this.prepare(body.caseId)
    this.idle()
    if(route==='mutate')return mutateBatch(this.db,this.batch,body)
    if(route==='fault'){this.gateway.faults.add(body);return {faults:this.gateway.faults.snapshot()}}
    if(route==='clear-faults'){this.gateway.faults.clear();return {ok:true}}
    if(route==='open') {
      if(!['a','b','admin'].includes(body.actor)||!this.batch)throw new Error('ACTOR_NOT_AVAILABLE')
      this.busy='Đang mở '+body.actor
      try {await this.browsers.openActor(body.actor,this.batch,{headed:true});return {opened:body.actor,headed:this.browsers.headed}}finally{this.busy=null}
    }
    if(route==='shutdown'){await this.browsers.close();setTimeout(()=>this.shutdown?.(),100);return {stopping:true}}
    throw new Error('INVALID_CONTROL')
  }
}
