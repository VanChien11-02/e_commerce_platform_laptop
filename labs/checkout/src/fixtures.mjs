import { randomUUID } from 'node:crypto'
import { ApiSession } from './api.mjs'
import { requireRunnable } from './scenarios.mjs'
export function validateMutation(input) {
  if(!input||Object.keys(input).some(k=>!['action','variantIndex','value'].includes(k)))throw new Error('Thao tác lab không hợp lệ.')
  const {action,variantIndex=0,value}=input
  if(!['price','stock','disable','enable','expire-voucher','quote-expire','quantity'].includes(action)||!Number.isInteger(variantIndex)||variantIndex<0||variantIndex>2)throw new Error('Thao tác lab không hợp lệ.')
  if(['price','stock','quantity'].includes(action)&&(!Number.isSafeInteger(value)||value<(action==='stock'?0:1)||value>(action==='price'?1000000000:100)))throw new Error('Giá trị lab vượt giới hạn.')
  return {action,variantIndex,...(value===undefined?{}:{value})}
}
export async function prepareBatch(db,base,caseId) {
  requireRunnable(caseId);await db.assertMarker();const tag=randomUUID().replaceAll('-','').slice(0,12),actors={}
  for(const name of ['a','b','admin']) {
    const email=`lab-${name}-${tag}@example.test`,password=randomUUID(),session=new ApiSession(base)
    const user=await session.register(email,password,`Lab ${name.toUpperCase()}`)
    actors[name]={id:user.id,email,password,session}
  }
  const created=await db.transaction(async client=>{
    await client.query("UPDATE public.users SET role='ADMIN' WHERE id=$1",[actors.admin.id])
    const product=await client.query("INSERT INTO public.products(brand_id,name,slug) SELECT id,$1,$2 FROM public.brands ORDER BY id LIMIT 1 RETURNING id",[`Lab Laptop ${tag}`,`lab-${tag}`])
    const productId=product.rows[0]?.id;if(!productId)throw new Error('Thiếu catalog seed V6.')
    const variants=[]
    for(const [index,[ram,ssd,price]] of [[16,512,20000000],[32,512,22000000],[16,1024,23000000]].entries()) {
      const sku=`LAB_${tag.toUpperCase()}_${ram}_${ssd}`,stock=caseId==='L11'&&index===0?1:5
      const row=await client.query(`INSERT INTO public.product_variants(product_id,sku,cpu_id,ram_gb,ssd_gb,gpu_id,color,list_price,warranty_months)
        SELECT $1,$2,cpu_id,$3,$4,gpu_id,'Silver',$5,24 FROM public.product_variants ORDER BY id LIMIT 1 RETURNING id`,[productId,sku,ram,ssd,price])
      const id=row.rows[0].id;variants.push({id,sku,ramGb:ram,ssdGb:ssd,price,initialStock:stock})
      await client.query("INSERT INTO public.stock_movements(variant_id,kind,delta,reason,actor_id) VALUES ($1,'ADJUSTMENT',$2,'Checkout lab seed',$3)",[id,stock,actors.admin.id])
    }
    const voucher=await client.query(`INSERT INTO public.vouchers(code,discount_type,discount_value,min_subtotal,usage_limit,usage_limit_per_user,starts_at,ends_at)
      VALUES ($1,'FIXED',1000000,10000000,$2,3,clock_timestamp()-interval '1 day',clock_timestamp()+interval '1 day') RETURNING id,code`,[`LAB_${tag.toUpperCase()}`,caseId==='L06'?1:20])
    const percent=await client.query(`INSERT INTO public.vouchers(code,discount_type,discount_value,max_discount,min_subtotal,usage_limit,usage_limit_per_user,starts_at,ends_at)
      VALUES ($1,'PERCENTAGE',10,2000000,0,20,3,clock_timestamp()-interval '1 day',clock_timestamp()+interval '1 day') RETURNING id,code`,[`LABP_${tag.toUpperCase()}`])
    return {productId,slug:`lab-${tag}`,variants,voucher:voucher.rows[0],percentVoucher:percent.rows[0]}
  })
  const batch={id:tag,caseId,createdAt:new Date().toISOString(),actors,...created}
  const twoRows=['L02','L09'].includes(caseId)
  const aQty=caseId==='L05'?2:1
  for(const [name,index,quantity] of [['a',0,aQty],...(twoRows?[['a',1,1]]:[]),['b',0,1]]) {
    const response=await actors[name].session.post('/cart/items',{variantId:created.variants[index].id,quantity})
    if(response.status!==201)throw new Error('Không seed được giỏ: '+response.body?.code)
  }
  return batch
}
export function publicBatch(batch) {
  if(!batch)return null
  return {id:batch.id,caseId:batch.caseId,createdAt:batch.createdAt,slug:batch.slug,productId:batch.productId,variants:batch.variants,voucher:batch.voucher,percentVoucher:batch.percentVoucher,
    actors:Object.fromEntries(Object.entries(batch.actors).map(([name,user])=>[name,{id:user.id,email:user.email}]))}
}
export async function mutateBatch(db,batch,input) {
  if(!batch)throw new Error('Chưa nạp tình huống.')
  const change=validateMutation(input),variant=batch.variants[change.variantIndex]
  await db.transaction(async client=>{
    if(change.action==='quote-expire'){
      await client.query("UPDATE public.checkout_quotes SET expires_at=created_at+interval '1 microsecond' WHERE user_id=ANY($1::bigint[]) AND order_id IS NULL",[[batch.actors.a.id,batch.actors.b.id]])
      return
    }
    const owned=await client.query('SELECT id FROM public.product_variants WHERE id=$1 AND product_id=$2 FOR UPDATE',[variant.id,batch.productId])
    if(owned.rowCount!==1)throw new Error('SKU không thuộc batch đang chạy.')
    if(change.action==='price')await client.query('UPDATE public.product_variants SET list_price=$1,sale_price=NULL WHERE id=$2',[change.value,variant.id])
    if(['disable','enable'].includes(change.action))await client.query('UPDATE public.product_variants SET active=$1 WHERE id=$2',[change.action==='enable',variant.id])
    if(change.action==='expire-voucher')await client.query("UPDATE public.vouchers SET ends_at=clock_timestamp()-interval '1 hour' WHERE id=$1 AND code=$2",[batch.voucher.id,batch.voucher.code])
    if(change.action==='quantity')await client.query('UPDATE public.cart_items SET quantity=$1 WHERE user_id=$2 AND variant_id=$3',[change.value,batch.actors.a.id,variant.id])
    if(change.action==='stock') {
      const current=await client.query('SELECT on_hand FROM public.sku_inventory WHERE variant_id=$1',[variant.id])
      const delta=change.value-(current.rows[0]?.on_hand||0)
      if(delta)await client.query("INSERT INTO public.stock_movements(variant_id,kind,delta,reason,actor_id) VALUES ($1,'ADJUSTMENT',$2,'Checkout lab manual adjustment',$3)",[variant.id,delta,batch.actors.admin.id])
    }
  })
  return change
}
export async function snapshot(db,batch) {
  if(!batch)return null
  return db.transaction(async client=>{
    const ids=Object.values(batch.actors).map(a=>a.id),variantIds=batch.variants.map(v=>v.id)
    const cart=await client.query('SELECT id,user_id,variant_id,quantity FROM public.cart_items WHERE user_id=ANY($1::bigint[]) ORDER BY id',[ids])
    const orders=await client.query("SELECT id,user_id,request_key,order_code,status,payment_method,payment_status,subtotal,discount,shipping_fee,total_due,delivery_snapshot->>'method' AS delivery_method,delivery_snapshot->>'provider' AS delivery_provider FROM public.orders WHERE user_id=ANY($1::bigint[]) ORDER BY id",[ids])
    const quotes=await client.query('SELECT id,user_id,created_at,expires_at,order_id FROM public.checkout_quotes WHERE user_id=ANY($1::bigint[]) ORDER BY created_at',[ids])
    const stock=await client.query('SELECT v.id,v.sku,v.active,coalesce(v.sale_price,v.list_price) AS unit_price,i.on_hand,i.available_qty FROM public.product_variants v LEFT JOIN public.sku_inventory i ON i.variant_id=v.id WHERE v.id=ANY($1::bigint[]) ORDER BY v.id',[variantIds])
    const voucher=await client.query("SELECT code,usage_limit,(SELECT count(*) FROM public.orders WHERE voucher_id=v.id AND status NOT IN ('CANCELLED','RETURNED')) AS used FROM public.vouchers v WHERE id=$1",[batch.voucher.id])
    const users=await client.query('SELECT id,role,deleted_at IS NOT NULL AS closed FROM public.users WHERE id=ANY($1::bigint[]) ORDER BY id',[ids])
    return {cart:cart.rows,orders:orders.rows,quotes:quotes.rows,stock:stock.rows,voucher:voucher.rows[0],users:users.rows}
  })
}
