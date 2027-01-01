import test from 'node:test'
import assert from 'node:assert/strict'
import { scenarios, requireRunnable } from '../src/scenarios.mjs'
import { validateMutation, prepareBatch } from '../src/fixtures.mjs'

test('catalog distinguishes seventeen executable scenarios from six gaps without pretending a gap passed',()=>{
  assert.equal(scenarios.filter(s=>s.kind==='run').length,17)
  assert.equal(scenarios.filter(s=>s.kind==='gap').length,6)
  assert.equal(new Set(scenarios.map(s=>s.id)).size,23)
  assert.equal(requireRunnable('L08').id,'L08')
  assert.throws(()=>requireRunnable('G03'));assert.throws(()=>requireRunnable('unknown'))
  for(const scenario of scenarios)assert.ok(scenario.title&&scenario.expected&&scenario.steps.length>0)
})
test('manual mutations allow only named actions and bounded numeric values',()=>{
  assert.deepEqual(validateMutation({action:'price',variantIndex:0,value:21000000}),{action:'price',variantIndex:0,value:21000000})
  for(const input of [{action:'sql',value:'DELETE FROM users'},{action:'price',variantIndex:4,value:2},{action:'stock',variantIndex:0,value:-1},{action:'price',variantIndex:0,value:1.5},{action:'price',variantIndex:0,value:1,userId:9}]) assert.throws(()=>validateMutation(input))
})
test('a bad marker rejects fixture setup before even registering a user through HTTP',async()=>{
  const db={async assertMarker(){throw new Error('marker rejected')}}
  await assert.rejects(prepareBatch(db,'http://127.0.0.1:1/api/v1','L01'),/marker rejected/)
})
