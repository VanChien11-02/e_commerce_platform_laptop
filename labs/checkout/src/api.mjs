/** Phiên test riêng. Không retry POST, không xuất token/cookie trong lỗi hoặc report. */
export class ApiSession {
  constructor(base){this.base=base;this.cookies=new Map();this.accessToken=null}
  async call(method,path,data) {
    const headers={'content-type':'application/json',cookie:[...this.cookies].map(([k,v])=>`${k}=${v}`).join('; ')}
    if(this.accessToken)headers.Authorization='Bearer '+this.accessToken
    if(method!=='GET')headers['X-XSRF-TOKEN']=decodeURIComponent(this.cookies.get('XSRF-TOKEN')||'')
    const response=await fetch(this.base+path,{method,headers,body:data===undefined?undefined:JSON.stringify(data),signal:AbortSignal.timeout(15000)})
    for(const cookie of response.headers.getSetCookie()){const pair=cookie.split(';')[0],at=pair.indexOf('=');this.cookies.set(pair.slice(0,at),pair.slice(at+1))}
    const text=await response.text();let body=null;try{body=text?JSON.parse(text):null}catch{throw new Error('API trả dữ liệu không phải JSON.')}
    return {status:response.status,body}
  }
  async register(email,password,fullName) {
    await this.call('GET','/health')
    const signed=await this.call('POST','/auth/register',{email,password,fullName,phone:'0901234567'})
    if(signed.status!==201)throw new Error('Không tạo được tài khoản lab: '+signed.body?.code)
    this.accessToken=signed.body.accessToken;this.user=signed.body.user;return this.user
  }
  async login(email,password) {
    await this.call('GET','/health');const signed=await this.call('POST','/auth/login',{email,password})
    if(signed.status!==200)throw new Error('Không đăng nhập được tài khoản lab.')
    this.accessToken=signed.body.accessToken;this.user=signed.body.user;return this.user
  }
  get(path){return this.call('GET',path)}
  post(path,data){return this.call('POST',path,data)}
}
