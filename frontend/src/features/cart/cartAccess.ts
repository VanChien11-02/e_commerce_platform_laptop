import { isModuleMockEnabled } from '../../shared/api/featureFlags'

export function canOpenCart(): boolean {
  return isModuleMockEnabled('auth') === isModuleMockEnabled('cart')
}
export function canUseDemoCheckout(): boolean {
  return isModuleMockEnabled('auth') && isModuleMockEnabled('cart') && isModuleMockEnabled('checkout')
}
export function canOpenCheckout(): boolean {
  const source = isModuleMockEnabled('auth')
  return (['cart', 'voucher', 'checkout', 'order'] as const).every(module => isModuleMockEnabled(module) === source)
}
export function canOpenOrders(): boolean {
  return isModuleMockEnabled('auth') === isModuleMockEnabled('order')
}
