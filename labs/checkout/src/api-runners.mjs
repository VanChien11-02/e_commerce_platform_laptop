import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { mutateBatch, snapshot } from './fixtures.mjs'
export async function orderInput(batch,name='a',{voucher=false,variantIndex=0,all=false,method='PICKUP',destination='NEAR'}={}) {
  const session=batch.actors[name].session,cart=await session.get('/cart');assert.equal(cart.status,200)
  const ids=cart.body.filter(line=>all||line.variantId===batch.variants[variantIndex].id).map(line=>line.id)
  const code=voucher?batch.voucher.code:null
  const settings=await session.get('/checkout/delivery-settings');assert.equal(settings.status,200)
  const address=method==='PICKUP'?settings.body.originAddress:settings.body.destinations.find(d=>d.code===destination)?.address
  const quoted=await session.post('/checkout/preview',{cartItemIds:ids,voucherCode:code,deliveryMethod:method,shippingAddress:address});assert.equal(quoted.status,200,'Preview phải hợp lệ trước khi tạo lỗi.')
  const quote=quoted.body
  return {requestKey:randomUUID(),quoteId:quote.quoteId,deliveryMethod:method,cartItemIds:ids,recipientName:`Lab ${name.toUpperCase()}`,recipientPhone:'0901234567',shippingAddress:quote.delivery.destinationAddress,paymentMethod:'COD',voucherCode:code,
    expectedQuote:{items:quote.items.map(({cartItemId,variantId,quantity,unitPrice})=>({cartItemId,variantId,quantity,unitPrice})),discountAmount:quote.discountAmount,shippingFee:quote.shippingFee,totalDue:quote.totalDue}}
}
const place=(batch,name,input)=>batch.actors[name].session.post('/checkout/orders',input)
const statusCode=(response,status,code)=>{assert.equal(response.status,status);if(code)assert.equal(response.body?.code,code)}
export const apiRunners={
  async L01({db,batch,check}) {
    const session=batch.actors.a.session
    statusCode(await session.post('/cart/items',{variantId:batch.variants[1].id,quantity:1}),201)
    const input=await orderInput(batch,'a',{variantIndex:1}),created=await place(batch,'a',input);statusCode(created,200)
    const item=created.body.items[0];assert.equal(item.variantId,batch.variants[1].id);assert.equal(item.unitPrice,22000000);assert.equal(item.warrantyMonths,24);assert.match(item.configuration,/32/)
    check('Snapshot đúng RAM32/SSD512 và giá22.000.000đ',{orderId:created.body.id,sku:item.sku,quantity:item.quantity})
  },
  async L02({batch,check}) {
    const input=await orderInput(batch),created=await place(batch,'a',input);statusCode(created,200)
    const cart=await batch.actors.a.session.get('/cart');assert.equal(cart.body.length,1);assert.equal(cart.body[0].variantId,batch.variants[1].id);assert.equal(created.body.items.length,1)
    check('Dòng không chọn vẫn ở giỏ',{remainingVariantId:cart.body[0].variantId,orderId:created.body.id})
  },
  async L03({db,batch,check}) {
    const input=await orderInput(batch);await mutateBatch(db,batch,{action:'price',variantIndex:0,value:21000000})
    statusCode(await place(batch,'a',input),409,'CHECKOUT_QUOTE_CHANGED');const state=await snapshot(db,batch);assert.equal(state.orders.length,0);assert.equal(state.cart.filter(c=>c.user_id===batch.actors.a.id).length,1)
    check('Giá đổi: rollback, giỏ nguyên',{orders:state.orders.length})
  },
  async L04({db,batch,check}) {
    const input=await orderInput(batch);await mutateBatch(db,batch,{action:'disable',variantIndex:0})
    statusCode(await place(batch,'a',input),409,'STOCK_UNAVAILABLE');assert.equal((await snapshot(db,batch)).orders.length,0);check('Variant tắt: không tạo đơn')
  },
  async L05({db,batch,check}) {
    const input=await orderInput(batch);await mutateBatch(db,batch,{action:'stock',variantIndex:0,value:1})
    statusCode(await place(batch,'a',input),409,'STOCK_UNAVAILABLE');const state=await snapshot(db,batch);assert.equal(state.orders.length,0);assert.equal(state.cart.find(c=>c.user_id===batch.actors.a.id).quantity,2)
    check('Thiếu tồn: giữ nguyên hai máy trong giỏ, chưa có đơn')
  },
  async L06({db,batch,check}) {
    const [a,b]=await Promise.all([orderInput(batch,'a',{voucher:true}),orderInput(batch,'b',{voucher:true})])
    const replies=await Promise.all([place(batch,'a',a),place(batch,'b',b)]);assert.deepEqual(replies.map(r=>r.status).sort(),[200,409]);assert.equal(replies.find(r=>r.status===409).body.code,'VOUCHER_LIMIT_REACHED')
    const state=await snapshot(db,batch);assert.equal(state.voucher.used,1);assert.equal(state.orders.length,1);assert.equal(state.cart.length,1)
    check('Một lượt voucher chỉ tạo một đơn',{statuses:replies.map(r=>r.status),used:state.voucher.used})
  },
  async L07({db,batch,check}) {
    const input=await orderInput(batch),[one,two]=await Promise.all([place(batch,'a',input),place(batch,'a',input)])
    statusCode(one,200);statusCode(two,200);assert.equal(one.body.id,two.body.id);assert.equal((await snapshot(db,batch)).orders.length,1)
    const history=await db.query('SELECT count(*) AS count FROM public.order_status_history WHERE order_id=$1',[one.body.id]);assert.equal(history.rows[0].count,1)
    check('Cùng key: một orderId, một lịch sử ban đầu',{orderId:one.body.id})
  },
  async L11({db,batch,check}) {
    const [a,b]=await Promise.all([orderInput(batch,'a'),orderInput(batch,'b')]),orders=await Promise.all([place(batch,'a',a),place(batch,'b',b)])
    orders.forEach(r=>statusCode(r,200));assert.equal((await snapshot(db,batch)).stock[0].available_qty,1)
    const replies=await Promise.all(orders.map(o=>batch.actors.admin.session.post(`/admin/orders/${o.body.id}/confirm`)))
    assert.deepEqual(replies.map(r=>r.status).sort(),[200,409]);const state=await snapshot(db,batch);assert.equal(state.orders.filter(o=>o.status==='CONFIRMED').length,1);assert.equal(state.stock[0].available_qty,0)
    check('Hai COD chờ hợp lệ; chỉ một đơn xác nhận giữ chiếc cuối',{confirmStatuses:replies.map(r=>r.status)})
  },
  async L12({db,batch,check}) {
    const before=await snapshot(db,batch),input=await orderInput(batch);statusCode(await batch.actors.b.session.post('/checkout/preview',{cartItemIds:input.cartItemIds,deliveryMethod:input.deliveryMethod,shippingAddress:input.shippingAddress}),404,'CART_ITEM_NOT_FOUND')
    statusCode(await place(batch,'b',{...input,requestKey:randomUUID()}),404,'CHECKOUT_QUOTE_NOT_FOUND')
    for(const field of ['userId','subtotal','shippingFee'])statusCode(await place(batch,'a',{...input,[field]:1}),400)
    const after=await snapshot(db,batch);assert.deepEqual(after.cart,before.cart);assert.deepEqual(after.orders,before.orders)
    check('B bị chặn cả preview và POST chốt đơn; giỏ hai khách không đổi')
  },
  async L13({db,batch,check}) {
    const input=await orderInput(batch),created=await place(batch,'a',input);statusCode(created,200)
    statusCode(await place(batch,'a',{...input,shippingAddress:'Địa chỉ lab khác'}),409,'CHECKOUT_REQUEST_KEY_REUSED')
    const recovered=await batch.actors.a.session.get('/checkout/orders/by-request-key/'+input.requestKey);statusCode(recovered,200);assert.equal(recovered.body.id,created.body.id);assert.equal((await snapshot(db,batch)).orders.length,1)
    check('Key cũ không tạo đơn mới khi thay địa chỉ',{orderId:created.body.id})
  },
  async L14({db,batch,check}) {
    const input=await orderInput(batch,'a',{voucher:true});await mutateBatch(db,batch,{action:'expire-voucher'})
    statusCode(await place(batch,'a',input),409,'VOUCHER_NOT_APPLICABLE');const state=await snapshot(db,batch);assert.equal(state.orders.length,0);assert.equal(state.voucher.used,0)
    check('Voucher hết hạn sau preview: chưa dùng lượt, chưa có đơn')
  },
  async L15({db,batch,check}) {
    const input=await orderInput(batch),created=await place(batch,'a',input);statusCode(created,200)
    const id=created.body.id,replies=await Promise.all([batch.actors.a.session.post(`/orders/${id}/cancel`,{reason:'Lab hủy trong lúc xác nhận'}),batch.actors.admin.session.post(`/admin/orders/${id}/confirm`)])
    const [cancel,confirm]=replies,state=await snapshot(db,batch),order=state.orders[0]
    if(cancel.status===403){assert.equal(cancel.body.code,'ORDER_CANCEL_FORBIDDEN');statusCode(confirm,200);assert.equal(order.status,'CONFIRMED')}
    else{statusCode(cancel,200);statusCode(confirm,409);assert.equal(order.status,'CANCELLED')}
    assert.equal(state.stock[0].available_qty,order.status==='CANCELLED'?5:4)
    const history=await db.query('SELECT status,count(*) AS count FROM public.order_status_history WHERE order_id=$1 GROUP BY status',[id]);assert.ok(history.rows.every(h=>h.count===1))
    check('Hủy/confirm tuần tự hợp lệ, tồn khớp trạng thái',{statuses:replies.map(r=>r.status),final:order.status,available:state.stock[0].available_qty})
  },
  async L16({db,batch,check}) {
    const input=await orderInput(batch),[order,closed]=await Promise.all([place(batch,'a',input),batch.actors.admin.session.call('DELETE','/admin/users/'+batch.actors.a.id)])
    const state=await snapshot(db,batch),user=state.users.find(u=>u.id===batch.actors.a.id)
    if(closed.status===204){assert.ok([401,409].includes(order.status));assert.equal(user.closed,true);assert.equal(state.orders.length,0)}
    else{assert.equal(closed.status,409);assert.equal(order.status,200);assert.equal(user.closed,false);assert.equal(state.orders.length,1)}
    check('Đóng tài khoản/checkout không tạo trạng thái mâu thuẫn',{checkout:order.status,close:closed.status,accountClosed:user.closed})
  },
}
