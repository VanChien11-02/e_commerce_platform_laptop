import http from 'node:http'
import { readFile } from 'node:fs/promises'
import { randomUUID, timingSafeEqual } from 'node:crypto'
import { FaultEngine } from './faults.mjs'
const pause=ms=>new Promise(r=>setTimeout(r,ms))
const cleanHeaders=headers=>Object.fromEntries(Object.entries(headers).filter(([k])=>!['connection','keep-alive','transfer-encoding','upgrade','proxy-authorization','proxy-authenticate'].includes(k.toLowerCase())))
const equal=(a,b)=>typeof a==='string'&&Buffer.byteLength(a)===Buffer.byteLength(b)&&timingSafeEqual(Buffer.from(a),Buffer.from(b))
export function summarizeRequest(path,buffer) {
  if(!/^\/api\/v1\/(cart|checkout)(\/|$)/.test(path))return {}
  try {
    const value=JSON.parse(buffer.toString()),out={}
    if(Array.isArray(value.cartItemIds))out.cartItemIds=value.cartItemIds.filter(Number.isSafeInteger).slice(0,100)
    for(const name of ['variantId','quantity'])if(Number.isSafeInteger(value[name]))out[name]=value[name]
    if(Number.isSafeInteger(value.expectedQuote?.totalDue))out.totalDue=value.expectedQuote.totalDue
    if(/^[0-9a-f]{8}-[0-9a-f-]{27}$/i.test(value.requestKey||''))out.attempt=value.requestKey.slice(0,8)
    return out
  }catch{return {}}
}
async function readBody(req,max=65536) {
  const chunks=[];let size=0
  for await(const chunk of req){size+=chunk.length;if(size>max)throw new Error('REQUEST_TOO_LARGE');chunks.push(chunk)}
  return Buffer.concat(chunks)
}
export function createGateway({backendUrl,viteUrl,origin,token,control=async()=>({}),assets,actorLabel=()=>null,clock=Date.now}) {
  const events=[],faults=new FaultEngine(clock),identities=new Map();let sequence=0
  const getOrigin=()=>typeof origin==='function'?origin():origin
  const json=(res,status,value)=>{res.writeHead(status,{'content-type':'application/json; charset=utf-8','cache-control':'no-store'});res.end(JSON.stringify(value))}
  const server=http.createServer(async(req,res)=>{
    const expected=getOrigin()
    if(req.headers.host!==new URL(expected).host)return json(res,403,{error:'HOST_REJECTED'})
    if(!req.url?.startsWith('/')||req.url.startsWith('//'))return json(res,400,{error:'ABSOLUTE_URL_REJECTED'})
    const path=(req.url||'/').split('?')[0]
    try {
      if(path.startsWith('/__lab/api/')) {
        if(!equal(req.headers['x-lab-control'],token)||(req.method!=='GET'&&req.headers.origin!==expected))return json(res,403,{error:'CONTROL_REJECTED'})
        if(req.method!=='GET'&&!String(req.headers['content-type']).startsWith('application/json'))return json(res,415,{error:'JSON_REQUIRED'})
        const body=req.method==='GET'?{}:JSON.parse((await readBody(req)).toString()||'{}')
        return json(res,200,await control({path:path.slice('/__lab/api/'.length),method:req.method,body,events,faults}))
      }
      if(path==='/__lab'||path==='/__lab/'||path.startsWith('/__lab/assets/')) {
        if(!assets)return json(res,404,{error:'NOT_FOUND'})
        const file=path.startsWith('/__lab/assets/')?path.slice('/__lab/assets/'.length):'index.html'
        if(!['index.html','console.mjs','console.css'].includes(file))return json(res,404,{error:'NOT_FOUND'})
        let content=await readFile(new URL(file,assets),'utf8')
        if(file==='index.html')content=content.replaceAll('__CONTROL_TOKEN__',token)
        res.writeHead(200,{'content-type':file.endsWith('.html')?'text/html; charset=utf-8':file.endsWith('.css')?'text/css':'text/javascript','cache-control':'no-store','content-security-policy':"default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'"});return res.end(content)
      }
      if(!path.startsWith('/api/v1/')) {
        const upstream=http.request(new URL(req.url,viteUrl),{method:req.method,headers:{...cleanHeaders(req.headers),host:new URL(viteUrl).host}},reply=>{res.writeHead(reply.statusCode,cleanHeaders(reply.headers));reply.pipe(res)})
        upstream.on('error',()=>{if(!res.headersSent)json(res,502,{error:'VITE_UNAVAILABLE'});else res.destroy()});req.pipe(upstream);return
      }
      const body=await readBody(req),fault=faults.take(req.method,path)
      const event={id:++sequence,correlationId:randomUUID(),method:req.method,path:path.slice(0,180),actor:actorLabel(identities.get(req.headers.authorization)),receivedAt:clock(),summary:summarizeRequest(path,body),fault:fault?{kind:fault.kind,delayMs:fault.delayMs}:null,outcome:'received'}
      events.push(event);if(events.length>500)events.shift()
      if(fault?.kind==='http-before'){event.status=fault.status;event.respondedAt=clock();event.outcome='failed-before-forward';return json(res,fault.status,{code:'LAB_INJECTED_FAILURE',message:'Lab: mô phỏng lỗi trước backend.'})}
      if(fault?.kind==='delay-before')await pause(fault.delayMs)
      event.forwardedAt=clock();event.outcome='forwarded'
      const upstream=http.request(new URL(req.url,backendUrl),{method:req.method,headers:{...cleanHeaders(req.headers),host:new URL(backendUrl).host,'x-lab-correlation-id':event.correlationId}},async reply=>{
        try {
          const chunks=[];let bytes=0
          for await(const chunk of reply){bytes+=chunk.length;if(bytes>8*1024*1024)throw new Error('RESPONSE_TOO_LARGE');chunks.push(chunk)}
          const buffer=Buffer.concat(chunks);event.backendAt=clock();event.status=reply.statusCode;event.outcome='backend-replied'
          try {const value=JSON.parse(buffer.toString());if(/^[A-Z0-9_]{1,64}$/.test(value.code||''))event.code=value.code
            if(/^\/api\/v1\/auth\/(login|register|refresh)$/.test(path)&&typeof value.accessToken==='string'&&Number.isSafeInteger(value.user?.id)){if(identities.size>500)identities.clear();identities.set('Bearer '+value.accessToken,value.user.id)}
          }catch{/* Không log nội dung trả về. */}
          if(fault?.kind==='delay-after')await pause(fault.delayMs)
          event.respondedAt=clock()
          if(fault?.kind==='reset-after'){event.outcome='reset-after-response';res.destroy();return}
          if(fault?.kind==='drop-after'){
            // Có header và một phần body để phân biệt với TCP reset trước header (Chrome có thể tự retry).
            event.outcome='dropped-after-response'
            res.writeHead(reply.statusCode,{...cleanHeaders(reply.headers),'content-length':String(Math.max(2,buffer.length))})
            res.write(buffer.subarray(0,1));await pause(25);res.destroy();return
          }
          event.outcome='delivered';res.writeHead(reply.statusCode,cleanHeaders(reply.headers));res.end(buffer)
        }catch{event.outcome='upstream-body-failed';if(!res.headersSent)json(res,502,{code:'LAB_UPSTREAM_FAILED'});else res.destroy()}
      })
      upstream.on('error',()=>{event.outcome='upstream-unavailable';event.status=502;event.respondedAt=clock();if(!res.headersSent)json(res,502,{code:'LAB_UPSTREAM_UNAVAILABLE'});else res.destroy()})
      upstream.setTimeout(20000,()=>upstream.destroy());upstream.end(body)
    }catch(error){if(!res.headersSent)json(res,error.message==='REQUEST_TOO_LARGE'?413:error.message==='LAB_BUSY'?409:400,{error:error.message==='LAB_BUSY'?'LAB_BUSY':'LAB_REQUEST_REJECTED'});else res.destroy()}
  })
  return {server,events,faults}
}
