import test from 'node:test'
import assert from 'node:assert/strict'
import { mkdtemp, readFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import path from 'node:path'
import { LabService } from '../src/service.mjs'
test('a failed seed still writes a failed result and never a success receipt',async()=>{
  const evidenceRoot=await mkdtemp(path.join(tmpdir(),'checkout-lab-test-'))
  const service=new LabService({db:{async assertMarker(){throw new Error('marker rejected')}},browsers:{async close(){}},origin:'http://127.0.0.1:1',evidenceRoot})
  service.gateway={faults:{clear(){}},events:[]}
  const result=await service.execute('L03',false)
  assert.equal(result.status,'failed');assert.match(result.error,/marker rejected/)
  assert.ok(result.evidenceDirectory)
  const saved=JSON.parse(await readFile(path.join(evidenceRoot,result.evidenceDirectory,'result.json'),'utf8'))
  assert.equal(saved.status,'failed');assert.equal(saved.caseId,'L03')
})
test('busy guard prevents preparing or mutating a batch while a run is active',async()=>{
  const service=new LabService({db:{},browsers:{},origin:'http://127.0.0.1:1'})
  service.initializing=false;service.busy='running'
  await assert.rejects(service.prepare('L03'),/LAB_BUSY/)
  await assert.rejects(service.control({path:'mutate',method:'POST',body:{action:'price',value:1}}),/LAB_BUSY/)
})
