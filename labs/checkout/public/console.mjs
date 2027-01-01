const $=id=>document.getElementById(id),token=document.querySelector('meta[name=lab-control]').content
let state=null,selected='L01',tab='result',acting=false,lastBatch=null
const money=value=>value===null?'Không khả dụng':new Intl.NumberFormat('vi-VN').format(value)+' đ'
const text=(tag,value,className)=>{const el=document.createElement(tag);el.textContent=String(value??'—');if(className)el.className=className;return el}
async function api(path,body) {
  const response=await fetch('/__lab/api/'+path,{method:body===undefined?'GET':'POST',headers:{'X-Lab-Control':token,'content-type':'application/json'},body:body===undefined?undefined:JSON.stringify(body)})
  const data=await response.json();if(!response.ok)throw new Error(data.error||'Điều khiển lab bị từ chối.');return data
}
function error(message){$('error').textContent=message;$('error').hidden=!message}
async function action(work){if(acting)return;acting=true;error('');renderDisabled();try{await work();await refresh()}catch(failure){error(failure.message)}finally{acting=false;renderDisabled()}}
function renderDisabled(){const busy=acting||Boolean(state?.busy)||!state?.ready,gap=state?.scenarios.find(s=>s.id===selected)?.kind==='gap'
  for(const button of document.querySelectorAll('[data-open],#set-price,#set-stock,#disable,#expire-voucher,#expire-quote,#slow-preview,#drop-order'))button.disabled=busy||!state?.batch
  $('prepare').disabled=busy||gap;$('run').disabled=busy||gap;$('clear-faults').disabled=busy
}
function selectCase(id){selected=id;renderCase();renderResult();renderDisabled()}
function renderCase(){const scenario=state.scenarios.find(s=>s.id===selected);$('case-id').textContent=scenario.id;$('case-kind').textContent=scenario.kind==='gap'?'CHƯA TÍCH HỢP':'RUNNER THẬT';$('case-kind').className='badge'+(scenario.kind==='gap'?' warning':'');$('case-title').textContent=scenario.title;$('case-expected').textContent=scenario.expected
  $('case-steps').replaceChildren(...scenario.steps.map(step=>text('li',step)))
  for(const button of $('case-list').querySelectorAll('button'))button.classList.toggle('selected',button.dataset.id===selected)
}
function table(rows,columns){const box=document.createElement('div');box.className='table-scroll';const table=document.createElement('table'),head=document.createElement('tr');columns.forEach(([key,label])=>head.append(text('th',label)));const thead=document.createElement('thead');thead.append(head);table.append(thead);const body=document.createElement('tbody')
  for(const row of rows){const tr=document.createElement('tr');for(const [key]of columns)tr.append(text('td',row[key]));body.append(tr)}table.append(body);box.append(table);return box}
function renderResult(){const result=state.results.find(r=>r.caseId===selected),root=$('result');if(!result){root.replaceChildren(text('p',state.scenarios.find(s=>s.id===selected)?.kind==='gap'?'Đây là khoảng trống tích hợp. Checklist đã chuẩn bị; không có kết quả pass giả.':'Chưa chạy ca này trong phiên hiện tại.','muted'));return}
  const heading=text('div','');heading.className='result-head';heading.append(text('h3',result.title),text('strong',result.status==='passed'?'ĐẠT':result.status==='failed'?'KHÔNG ĐẠT':'ĐANG CHẠY',result.status==='passed'?'pass':'fail'))
  const items=text('ul','');items.className='checks';for(const check of result.checks){const item=text('li',check.label);if(Object.keys(check.actual||{}).length)item.append(text('pre',JSON.stringify(check.actual,null,2)));items.append(item)}
  root.replaceChildren(heading,text('p',`Batch ${result.batchId||'đang tạo'} · ${result.startedAt}`,'muted'),items)
  if(result.error)root.append(text('p',result.error,'fail'))
  if(result.before&&result.after){const details=document.createElement('details');details.append(text('summary','Xem snapshot trước / sau'),text('pre',JSON.stringify({before:result.before,after:result.after},null,2)));root.append(details)}
}
function waterfall(events){const selected=events.filter(e=>e.path.includes('/checkout/')).slice(-10),svg=document.createElementNS('http://www.w3.org/2000/svg','svg');if(!selected.length)return svg
  const start=Math.min(...selected.map(e=>e.receivedAt)),end=Math.max(...selected.map(e=>e.respondedAt||Date.now())),span=Math.max(100,end-start),x=time=>260+(time-start)/span*610
  svg.setAttribute('viewBox',`0 0 950 ${50+selected.length*35}`);svg.setAttribute('class','waterfall');svg.setAttribute('role','img');svg.setAttribute('aria-label','Waterfall request: xanh dương là xử lý backend, cam là delay phản hồi; thứ tự request giữ nguyên để thấy response về ngược.')
  function node(tag,attrs,label){const item=document.createElementNS(svg.namespaceURI,tag);for(const [key,value]of Object.entries(attrs))item.setAttribute(key,String(value));if(label)item.textContent=label;svg.append(item);return item}
  node('text',{x:0,y:16,class:'chart-legend'},'Backend → delay phản hồi → browser nhận / bị cắt')
  selected.forEach((e,index)=>{const y=43+index*35,endTime=e.respondedAt||Date.now(),backend=e.backendAt||endTime,forward=e.forwardedAt||e.receivedAt
    node('text',{x:0,y:y+4,class:'chart-label'},`#${e.id} ${e.method} ${e.path.split('/').slice(-1)[0]}`)
    node('rect',{x:x(e.receivedAt),y:y-5,width:Math.max(1,x(endTime)-x(e.receivedAt)),height:10,class:'chart-total'})
    node('rect',{x:x(forward),y:y-5,width:Math.max(2,x(backend)-x(forward)),height:10,class:'chart-backend'})
    if(e.backendAt&&endTime>backend)node('rect',{x:x(backend),y:y-5,width:Math.max(2,x(endTime)-x(backend)),height:10,class:'chart-delay'})
    node('circle',{cx:x(endTime),cy:y,r:5,class:e.outcome==='dropped-after-response'?'chart-dropped':'chart-response'})
    node('text',{x:885,y:y+4,class:'chart-label'},`${endTime-e.receivedAt}ms`)
  });return svg
}
function renderTimeline(){const current=state.events.filter(e=>!state.batch||e.receivedAt>=Date.parse(state.batch.createdAt)),events=current.slice(-70).reverse(),rows=events.map(e=>({id:`#${e.id} ${e.actor||''}`,method:e.method,path:e.path,status:e.status??'…',outcome:e.outcome,duration:e.respondedAt?`${e.respondedAt-e.receivedAt}ms`:'đang chờ',backend:e.backendAt?`${e.backendAt-e.receivedAt}ms`:'—',fault:e.fault?`${e.fault.kind} ${e.fault.delayMs||''}`:'—',event:e}))
  const box=table(rows,[['id','Request'],['method','Method'],['path','API'],['status','HTTP'],['backend','Backend trả'],['duration','Browser nhận'],['outcome','Kết quả'],['fault','Fault']])
  $('timeline').replaceChildren(waterfall(current),box);$('faults').textContent=state.faults.length?state.faults.map(f=>`${f.kind}: ${f.method} ${f.path} · còn${f.remaining} lượt`).join(' | '):'Không có fault đang chờ.'
}
function renderData(){const root=$('data');root.replaceChildren();if(!state.snapshot)return
  for(const [name,rows,columns]of [['Giỏ hàng',state.snapshot.cart,[['id','Dòng'],['user_id','Khách'],['variant_id','Variant'],['quantity','SL']]],['Đơn hàng',state.snapshot.orders,[['id','Đơn'],['user_id','Khách'],['status','Trạng thái'],['payment_method','Payment'],['delivery_method','Nhận máy'],['shipping_fee','Phí giao'],['total_due','Tổng thu']]],['Báo giá',state.snapshot.quotes??[],[['id','Quote'],['user_id','Khách'],['expires_at','Hết hạn (DB)'],['order_id','Đã dùng cho đơn']]],['Tồn và giá',state.snapshot.stock,[['id','Variant'],['sku','SKU'],['active','Đang bán'],['unit_price','Giá'],['on_hand','Vật lý'],['available_qty','Khả dụng']]]]){const block=text('section','','data-block');block.append(text('h4',name),table(rows,columns));root.append(block)}
  root.append(text('h4','Voucher / tài khoản'),text('pre',JSON.stringify({voucher:state.snapshot.voucher,users:state.snapshot.users},null,2)))
}
function render(){if(!state)return;$('health').textContent=state.ready?'● Lab sẵn sàng':'Đang khởi tạo…';$('busy').hidden=!state.busy;$('busy').textContent=state.busy||''
  if(!$('case-list').children.length){$('case-count').textContent=`${state.scenarios.filter(s=>s.kind==='run').length} ca · ${state.scenarios.filter(s=>s.kind==='gap').length} khoảng trống`;for(const scenario of state.scenarios){const button=text('button','');button.className='case-option'+(scenario.kind==='gap'?' gap':'');button.dataset.id=scenario.id;button.append(text('small',scenario.id),document.createTextNode(scenario.title));button.addEventListener('click',()=>selectCase(scenario.id));$('case-list').append(button)}renderCase()
    for(const fixture of state.routeFixtures){const option=text('option',fixture.label);option.value=fixture.id;$('route-fixture').append(option)}void calculateFixture()}
  if(state.batch?.id!==lastBatch){lastBatch=state.batch?.id;$('batch-info').textContent=state.batch?`Batch ${state.batch.id} · ${state.batch.caseId} · voucher ${state.batch.voucher.code}`:'Chưa có batch';$('variant').replaceChildren(...(state.batch?.variants||[]).map((variant,index)=>{const option=text('option',`RAM${variant.ramGb}/SSD${variant.ssdGb} · #${variant.id}`);option.value=index;return option}))}
  renderResult();if(tab==='timeline')renderTimeline();if(tab==='data')renderData();renderDisabled()
}
async function refresh(){try{state=await api('state');render();if(state.lastError&&!state.busy)error(state.lastError)}catch(failure){$('health').textContent='Mất kết nối lab';error(failure.message)}}
async function calculate(distance,errorCode){try{const result=await api('shipping',{distanceMeters:distance});$('route-error').textContent=errorCode?`Fixture: ${errorCode}. Không tự chuyển thành phí0đ.`:'Khoảng cách giả lập, không phải kết quả Google.';$('delivery-options').replaceChildren(...result.options.map(option=>{const card=text('article','','delivery-option'+(!option.available?' unavailable':''));card.append(text('h4',option.label),text('div',money(option.fee),'fee'),text('p',option.eta),text('p',option.reason||'Trong vùng phục vụ'));return card}))}catch(failure){error(failure.message)}}
async function calculateFixture(){const fixture=state.routeFixtures.find(f=>f.id===$('route-fixture').value);$('distance').value=fixture.distanceMeters??'';await calculate(fixture.distanceMeters,fixture.error)}
$('prepare').addEventListener('click',()=>action(()=>api('prepare',{caseId:selected})))
$('run').addEventListener('click',()=>action(()=>api('run',{caseId:selected,headed:$('headed').checked})))
for(const button of document.querySelectorAll('[data-open]'))button.addEventListener('click',()=>action(()=>api('open',{actor:button.dataset.open})))
const mutate=(action,value)=>api('mutate',{action,variantIndex:Number($('variant').value),...(value===undefined?{}:{value})})
$('set-price').addEventListener('click',()=>action(()=>mutate('price',Number($('price').value))))
$('set-stock').addEventListener('click',()=>action(()=>mutate('stock',Number($('stock').value))))
$('disable').addEventListener('click',()=>action(()=>mutate('disable')))
$('expire-voucher').addEventListener('click',()=>action(()=>mutate('expire-voucher')))
$('expire-quote').addEventListener('click',()=>action(()=>mutate('quote-expire')))
$('slow-preview').addEventListener('click',()=>action(()=>api('fault',{method:'POST',path:'/api/v1/checkout/preview',kind:'delay-after',delayMs:1800})))
$('drop-order').addEventListener('click',()=>action(()=>api('fault',{method:'POST',path:'/api/v1/checkout/orders',kind:'drop-after'})))
$('clear-faults').addEventListener('click',()=>action(()=>api('clear-faults',{})))
$('route-fixture').addEventListener('change',()=>void calculateFixture())
$('calculate').addEventListener('click',()=>void calculate($('distance').value===''?null:Number($('distance').value)))
for(const button of document.querySelectorAll('[data-tab]'))button.addEventListener('click',()=>{tab=button.dataset.tab;for(const other of document.querySelectorAll('[data-tab]'))other.setAttribute('aria-selected',String(other===button));for(const panel of document.querySelectorAll('.tab-panel'))panel.hidden=panel.id!=='tab-'+tab;render()})
await refresh();setInterval(()=>{if(!document.hidden)void refresh()},750)
