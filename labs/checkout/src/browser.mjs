import { chromium } from 'playwright'
import { existsSync } from 'node:fs'
export const waitFor=async(check,message,timeout=12000)=>{
  const end=Date.now()+timeout
  while(Date.now()<end){const value=await check();if(value)return value;await new Promise(r=>setTimeout(r,40))}
  throw new Error(message)
}
export class BrowserManager {
  constructor(origin,executablePath){this.origin=origin;this.executablePath=executablePath;this.browser=null;this.headed=null;this.contexts=[];this.pages=new Map()}
  async launch(headed=true) {
    if(this.browser&&(!this.browser.isConnected()||this.headed!==headed))await this.close()
    if(this.browser)return this.browser
    const candidates=[this.executablePath,process.env.LAB_BROWSER_EXECUTABLE,'C:/Program Files/Google/Chrome/Application/chrome.exe','C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'].filter(Boolean)
    const executablePath=candidates.find(existsSync)
    this.browser=await chromium.launch({headless:!headed,...(executablePath?{executablePath}:{}),args:['--no-proxy-server']});this.headed=headed;return this.browser
  }
  async openActor(name,batch,{headed=true,route='/checkout',reuse=true}={}) {
    const browser=await this.launch(headed)
    if(reuse&&this.pages.has(name)){const page=this.pages.get(name);if(!page.isClosed()){await page.bringToFront();return page}}
    const context=await browser.newContext({viewport:{width:1400,height:960}})
    this.contexts.push(context);const page=await context.newPage(),actor=batch.actors[name]
    const target=name==='admin'?'/admin/orders':route
    await page.goto(`${this.origin}/login?redirect=${encodeURIComponent(target)}`)
    await page.locator('input[name=email]').fill(actor.email);await page.locator('input[name=password]').fill(actor.password)
    await page.getByRole('button',{name:'Đăng nhập',exact:true}).click();await page.waitForURL(this.origin+target)
    if(name==='admin')await page.getByRole('heading',{name:'Quản lý đơn hàng',exact:true}).waitFor().catch(async()=>{await page.locator('main').waitFor()})
    else await page.getByRole('heading',{name:route==='/cart'?'Giỏ hàng của bạn':'Kiểm tra và đặt hàng',exact:true}).waitFor()
    this.pages.set(name,page);return page
  }
  async close(){if(this.browser)await this.browser.close();this.browser=null;this.headed=null;this.contexts=[];this.pages.clear()}
}
