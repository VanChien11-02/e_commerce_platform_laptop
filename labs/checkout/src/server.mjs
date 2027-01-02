import { readFile } from 'node:fs/promises'
import path from 'node:path'
import { createGateway } from './gateway.mjs'
import { LabDatabase } from './database.mjs'
import { BrowserManager } from './browser.mjs'
import { LabService } from './service.mjs'
import { runtimeRoot, origin } from './config.mjs'
const config=JSON.parse(await readFile(path.join(runtimeRoot,'config.json'),'utf8'))
const db=new LabDatabase(config);await db.assertMarker()
const browsers=new BrowserManager(origin,config.browserExecutable)
const service=new LabService({db,browsers,origin})
const gateway=createGateway({origin,backendUrl:'http://127.0.0.2:18081',viteUrl:'http://127.0.0.2:15175',token:config.controlToken,assets:new URL('../public/',import.meta.url),
  actorLabel:id=>Object.entries(service.batch?.actors||{}).find(([,actor])=>actor.id===id)?.[0]||null,control:input=>service.control(input)})
service.gateway=gateway
service.shutdown=async()=>{await browsers.close();await db.close();gateway.server.close(()=>process.exit(0));gateway.server.closeAllConnections()}
process.on('SIGINT',service.shutdown);process.on('SIGTERM',service.shutdown)
gateway.server.listen(15174,'127.0.0.2',async()=>{
  try {await service.seed('L01');service.initializing=false;console.log('Checkout lab ready: '+origin+'/__lab/')}
  catch(error){service.lastError=service.sanitize(error.message);service.initializing=false;console.error('Lab seed failed; see console status.')}
})
