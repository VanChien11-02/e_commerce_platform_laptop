import { existsSync } from 'node:fs'
import { readFile, writeFile, mkdir } from 'node:fs/promises'
import { randomUUID, randomBytes } from 'node:crypto'
import path from 'node:path'
import { LabDatabase } from './database.mjs'
import { runtimeRoot,labRoot,origin,guardDatabaseUrl } from './config.mjs'
import { scenarios } from './scenarios.mjs'
import { waitFor } from './browser.mjs'
if(existsSync(path.join(labRoot,'.env')))process.loadEnvFile(path.join(labRoot,'.env'))
await mkdir(runtimeRoot,{recursive:true})
const configFile=path.join(runtimeRoot,'config.json')
const command=process.argv[2]
if(command==='init') {
  const config=existsSync(configFile)?JSON.parse(await readFile(configFile,'utf8')):{dbUrl:process.env.LAB_DB_URL||'jdbc:postgresql://127.0.0.1:55433/laptop_store_checkout_lab',dbUser:process.env.LAB_DB_USERNAME||'laptop_store',dbPassword:process.env.LAB_DB_PASSWORD||'local-lab-only',marker:randomUUID(),controlToken:randomBytes(32).toString('hex'),browserExecutable:process.env.LAB_BROWSER_EXECUTABLE||null,demoPasswords:{admin:randomUUID(),customerA:randomUUID(),customerB:randomUUID()}}
  guardDatabaseUrl(config.dbUrl)
  await writeFile(configFile,JSON.stringify(config,null,2),{mode:0o600})
  const db=new LabDatabase(config)
  try{await db.initialize();console.log('Dedicated DB/marker ready: laptop_store_checkout_lab. Secrets stored only in ignored runtime.')}finally{await db.close()}
} else if(command==='smoke') {
  const config=JSON.parse(await readFile(configFile,'utf8'))
  const control=async(path,data)=>{
    const response=await fetch(origin+'/__lab/api/'+path,{method:data===undefined?'GET':'POST',headers:{Origin:origin,'X-Lab-Control':config.controlToken,'content-type':'application/json'},body:data===undefined?undefined:JSON.stringify(data),signal:AbortSignal.timeout(20000)})
    if(!response.ok)throw new Error('Lab control rejected: '+response.status)
    return response.json()
  }
  await waitFor(async()=>{const state=await control('state');return state.ready&&!state.busy},'Lab chưa sẵn sàng.',30000)
  const selected=process.argv.slice(3).length?process.argv.slice(3):scenarios.filter(s=>s.kind==='run').map(s=>s.id),results=[]
  for(const id of selected){
    await control('run',{caseId:id,headed:false})
    const state=await waitFor(async()=>{const state=await control('state');return !state.busy&&state.results[0]?.caseId===id?state:null},'Scenario timeout: '+id,60000)
    const result=state.results[0];results.push(result);console.log(`${id}: ${result.status}${result.error?' — '+result.error:''}`)
  }
  await writeFile(path.join(runtimeRoot,'smoke-results.json'),JSON.stringify({createdAt:new Date().toISOString(),results},null,2))
  if(results.some(r=>r.status!=='passed'))process.exitCode=1
} else {throw new Error('Use init or smoke [L01 L02 ...].')}
