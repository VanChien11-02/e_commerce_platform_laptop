import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import path from 'node:path'
import {runtimeRoot} from '../src/config.mjs'
import {LabDatabase} from '../src/database.mjs'
const report=JSON.parse(await readFile(path.join(runtimeRoot,'smoke-results.json'),'utf8'))
test('L10 receipt proves the displayed quantity was actually committed and removed from cart',async()=>{
  const result=report.results.find(r=>r.caseId==='L10');assert.equal(result.status,'passed')
  assert.equal(result.after.orders.length,1,'L10 phải chốt một đơn, không chỉ kiểm tra giao diện.')
  const order=result.after.orders[0];assert.equal(order.total_due,40000000)
  assert.equal(result.after.cart.filter(c=>c.user_id===order.user_id).length,0)
  const config=JSON.parse(await readFile(path.join(runtimeRoot,'config.json'),'utf8')),db=new LabDatabase(config)
  try{const items=await db.query('SELECT quantity,unit_price,line_total FROM public.order_items WHERE order_id=$1',[order.id]);assert.equal(items.rows.length,1);assert.deepEqual(items.rows[0],{quantity:2,unit_price:20000000,line_total:40000000})}finally{await db.close()}
})
test('L12 receipt includes a rejected final-order POST by B and unchanged carts',()=>{
  const result=report.results.find(r=>r.caseId==='L12');assert.equal(result.status,'passed')
  assert.ok(result.timeline.some(e=>e.actor==='b'&&e.method==='POST'&&e.path==='/api/v1/checkout/orders'&&e.status===404&&e.code==='CHECKOUT_QUOTE_NOT_FOUND'),'Phải thử quyền sở hữu quote ở POST chốt đơn.')
  assert.deepEqual(result.after.cart,result.before.cart);assert.deepEqual(result.after.orders,result.before.orders)
})
