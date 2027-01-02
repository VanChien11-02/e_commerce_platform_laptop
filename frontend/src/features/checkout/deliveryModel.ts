import type { CheckoutQuote, DeliveryMethod } from './types'
export const normalizeAddress = (address: string) => address.trim().replace(/[\s\p{Z}]+/gu, ' ').normalize('NFC')
export function canResolveDeliveryOptions(provider:string|undefined,method:DeliveryMethod|null,address:string,checkedAddress:string|null,stable:boolean){
  return method!=='PICKUP'&&stable&&(provider!=='GOOGLE'||(address.length>=10&&checkedAddress===address))
}
export function deliveryQueryKey(userId: number, ids: number[], voucher: string | null, address: string, method: DeliveryMethod | null, cartVersion: number) {
  return ['checkout-preview', userId, [...ids].sort((a,b)=>a-b).join(','), voucher, normalizeAddress(address), method, cartVersion] as const
}
export function millisecondsUntilExpiry(quote: Pick<CheckoutQuote,'serverNow'|'expiresAt'>, elapsedMs: number): number {
  const lifetime = Date.parse(quote.expiresAt) - Date.parse(quote.serverNow)
  return Number.isFinite(lifetime) ? Math.max(0, lifetime - Math.max(0, elapsedMs)) : 0
}
export function quoteMatchesContext(quote: CheckoutQuote | undefined, ids: number[], address: string, method: DeliveryMethod | null): quote is CheckoutQuote {
  return Boolean(quote?.quoteId && quote.delivery?.method === method && normalizeAddress(quote.delivery.destinationAddress) === normalizeAddress(address)
    && quote.items.length === ids.length && quote.items.every(item=>ids.includes(item.cartItemId)))
}
