import test from 'node:test'
import assert from 'node:assert/strict'
import http from 'node:http'
import { once } from 'node:events'
import { FaultEngine } from '../src/faults.mjs'
import { createGateway, summarizeRequest } from '../src/gateway.mjs'
import { sampleDeliveryOptions, routeFixtures } from '../src/shipping-fixtures.mjs'
import { guardDatabaseUrl } from '../src/config.mjs'

test('faults expire, consume once, are bounded and preserve phase semantics', () => {
  let now=100; const faults=new FaultEngine(()=>now)
  faults.add({method:'POST',path:'/api/v1/checkout/orders',kind:'drop-after',times:1,ttlMs:1000})
  assert.equal(faults.take('GET','/api/v1/checkout/orders'),null)
  assert.equal(faults.take('POST','/api/v1/checkout/orders').kind,'drop-after')
  assert.equal(faults.take('POST','/api/v1/checkout/orders'),null)
  faults.add({method:'POST',path:'/api/v1/checkout/preview',kind:'delay-after',delayMs:1500,ttlMs:1000})
  now=1101; assert.equal(faults.take('POST','/api/v1/checkout/preview'),null)
  assert.throws(()=>faults.add({method:'POST',path:'/api/v1/auth/login',kind:'drop-after'}))
  assert.throws(()=>faults.add({method:'POST',path:'/api/v1/checkout/orders',kind:'delay-after',delayMs:60001}))
})
test('logs only numeric cart IDs/quantity and never auth, address or arbitrary fields', () => {
  assert.deepEqual(summarizeRequest('/api/v1/auth/login',Buffer.from('{"password":"secret"}')), {})
  const summary=summarizeRequest('/api/v1/checkout/orders',Buffer.from(JSON.stringify({cartItemIds:[3],recipientName:'private',shippingAddress:'private street',requestKey:'uuid',expectedQuote:{totalDue:20000000},password:'secret'})))
  assert.deepEqual(summary,{cartItemIds:[3],totalDue:20000000})
  assert.equal(JSON.stringify(summary).includes('private'),false)
})
test('database URL refuses review, test, options and malformed names before connecting', () => {
  assert.equal(guardDatabaseUrl('jdbc:postgresql://127.0.0.1:55433/laptop_store_checkout_lab').database,'laptop_store_checkout_lab')
  for(const value of ['postgresql://localhost/laptop_store_voucher','postgresql://localhost/laptop_store_test','postgresql://localhost/laptop_store_checkout_lab?currentSchema=public','postgresql://localhost/laptop_store_checkout_lab/other']) assert.throws(()=>guardDatabaseUrl(value))
})
test('sample tariffs use integer road meters, explicit bounds and ceiling on excess km', () => {
  const fee=(meters,method)=>sampleDeliveryOptions(meters).find(o=>o.id===method)
  assert.equal(fee(5000,'STANDARD').fee,20000); assert.equal(fee(5001,'STANDARD').fee,23000)
  assert.equal(fee(12200,'STANDARD').fee,44000); assert.equal(fee(12200,'EXPRESS').fee,85000)
  assert.equal(fee(20000,'EXPRESS').available,true); assert.equal(fee(20001,'EXPRESS').available,false)
  assert.equal(fee(50000,'STANDARD').available,true); assert.equal(fee(50001,'STANDARD').available,false)
  assert.equal(fee(null,'PICKUP').fee,0); assert.equal(fee(null,'STANDARD').fee,null)
  assert.throws(()=>sampleDeliveryOptions(-1)); assert.throws(()=>sampleDeliveryOptions(1.5))
  assert.ok(routeFixtures.some(f=>f.error==='QUOTA_EXCEEDED'))
})

async function fixture(t) {
  let commits=0
  const backend=http.createServer((req,res)=>{req.resume(); req.on('end',()=>{commits++;res.setHeader('content-type','application/json');res.end(JSON.stringify({id:commits}))})})
  backend.listen(0,'127.0.0.1'); await once(backend,'listening')
  let origin=''; const gateway=createGateway({backendUrl:`http://127.0.0.1:${backend.address().port}`,viteUrl:`http://127.0.0.1:${backend.address().port}`,origin:()=>origin,token:'control-secret',control:async()=>({ok:true})})
  gateway.server.listen(0,'127.0.0.1');await once(gateway.server,'listening');origin=`http://127.0.0.1:${gateway.server.address().port}`
  t.after(async()=>{gateway.server.closeAllConnections();backend.closeAllConnections();await Promise.all([new Promise(r=>gateway.server.close(r)),new Promise(r=>backend.close(r))])})
  return {gateway,origin,commits:()=>commits}
}
test('control rejects wrong Origin, token and Host and accepts a legitimate local control',async t=>{
  const {origin}=await fixture(t), path=origin+'/__lab/api/prepare'
  const post=headers=>fetch(path,{method:'POST',headers:{'content-type':'application/json',...headers},body:'{}'})
  assert.equal((await post({Origin:origin})).status,403)
  assert.equal((await post({Origin:'https://unrelated.example','X-Lab-Control':'control-secret'})).status,403)
  assert.equal((await post({Origin:origin,'X-Lab-Control':'control-secret'})).status,200)
  const reply=await new Promise(resolve=>{const req=http.request(path,{method:'POST',headers:{Host:'attacker.example',Origin:origin,'X-Lab-Control':'control-secret','content-type':'application/json'}},res=>{res.resume();resolve(res.statusCode)});req.end('{}')})
  assert.equal(reply,403)
})
test('drop-after commits exactly once, closes response and leaves a redacted timing record',async t=>{
  const {gateway,origin,commits}=await fixture(t)
  gateway.faults.add({method:'POST',path:'/api/v1/checkout/orders',kind:'drop-after'})
  const response=await fetch(origin+'/api/v1/checkout/orders',{method:'POST',headers:{Authorization:'Bearer secret','content-type':'application/json'},body:'{"shippingAddress":"private street","cartItemIds":[5]}'})
  assert.equal(response.status,200)
  await assert.rejects(response.text())
  assert.equal(commits(),1); assert.equal(gateway.events.length,1)
  const event=gateway.events[0]; assert.ok(event.backendAt>=event.forwardedAt); assert.equal(event.outcome,'dropped-after-response');assert.equal(event.status,200)
  assert.equal(JSON.stringify(event).includes('secret'),false);assert.equal(JSON.stringify(event).includes('private'),false)
})
test('delay-after can deliver newer response first without reversing backend order',async t=>{
  const {gateway,origin,commits}=await fixture(t)
  gateway.faults.add({method:'POST',path:'/api/v1/checkout/preview',kind:'delay-after',delayMs:180})
  const delivered=[]
  const first=fetch(origin+'/api/v1/checkout/preview',{method:'POST',body:'{}'}).then(async r=>{delivered.push((await r.json()).id)})
  while(commits()<1) await new Promise(r=>setTimeout(r,5))
  const second=fetch(origin+'/api/v1/checkout/preview',{method:'POST',body:'{}'}).then(async r=>{delivered.push((await r.json()).id)})
  await Promise.all([first,second]);assert.deepEqual(delivered,[2,1]);assert.equal(commits(),2)
})
test('gateway refuses absolute-form proxy requests even with a permitted Host',async t=>{
  const {origin}=await fixture(t)
  const status=await new Promise(resolve=>{const req=http.request(origin,{path:'http://127.0.0.1:1/',headers:{Host:new URL(origin).host}},reply=>{reply.resume();resolve(reply.statusCode)});req.end()})
  assert.equal(status,400)
})
