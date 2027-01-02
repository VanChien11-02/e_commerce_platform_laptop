import { fileURLToPath } from 'node:url'
import path from 'node:path'
export const labRoot=fileURLToPath(new URL('../',import.meta.url))
export const repoRoot=path.resolve(labRoot,'../..')
export const runtimeRoot=path.join(labRoot,'.runtime')
export const origin='http://127.0.0.2:15174'
export function guardDatabaseUrl(value) {
  const url=new URL(String(value).replace(/^jdbc:/,''))
  if(!['postgresql:','postgres:'].includes(url.protocol)||url.pathname!=='/laptop_store_checkout_lab'||url.search||url.hash)
    throw new Error('Lab chỉ được dùng DB laptop_store_checkout_lab, không kèm options.')
  return {host:url.hostname,port:Number(url.port||5432),database:'laptop_store_checkout_lab'}
}
