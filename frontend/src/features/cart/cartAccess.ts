import { isModuleMockEnabled } from '../../shared/api/featureFlags'

export function canOpenCart(): boolean {
  return isModuleMockEnabled('auth') === isModuleMockEnabled('cart')
}
export function canUseDemoCheckout(): boolean {
  return isModuleMockEnabled('auth') && isModuleMockEnabled('cart') && isModuleMockEnabled('checkout')
}
