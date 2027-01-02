const kinds=new Set(['delay-before','delay-after','drop-after','reset-after','http-before'])
export class FaultEngine {
  constructor(clock=Date.now) {this.clock=clock;this.rules=[];this.sequence=0}
  add(input) {
    const {method='POST',path,prefix=false,kind,delayMs=0,times=1,ttlMs=60000,status=503}=input
    if(!['GET','POST','PATCH','DELETE'].includes(method)||!/^\/api\/v1\/(checkout|cart|products)(\/|$)/.test(path||'')||path.includes('?')||!kinds.has(kind)) throw new Error('Fault chỉ dùng cho API cart/checkout/products.')
    if(!Number.isInteger(delayMs)||delayMs<0||delayMs>10000||!Number.isInteger(times)||times<1||times>20||!Number.isInteger(ttlMs)||ttlMs<1||ttlMs>300000||![408,429,500,503].includes(status)) throw new Error('Fault vượt giới hạn an toàn.')
    this.rules=this.rules.filter(r=>r.expiresAt>this.clock()&&r.remaining>0)
    if(this.rules.length>=20) throw new Error('Tối đa20 fault.')
    const rule={id:++this.sequence,method,path,prefix:Boolean(prefix),kind,delayMs,remaining:times,expiresAt:this.clock()+ttlMs,status}
    this.rules.push(rule);return {...rule}
  }
  take(method,path) {
    const rule=this.rules.find(r=>r.expiresAt>this.clock()&&r.remaining>0&&r.method===method&&(r.prefix?path.startsWith(r.path):path===r.path))
    if(!rule)return null
    rule.remaining--;return {...rule}
  }
  snapshot(){return this.rules.filter(r=>r.expiresAt>this.clock()&&r.remaining>0).map(r=>({...r}))}
  clear(){this.rules=[]}
}
