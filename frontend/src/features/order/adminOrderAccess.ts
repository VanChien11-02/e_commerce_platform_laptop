import { isModuleMockEnabled } from '../../shared/api/featureFlags'

export function canOpenOrderAdmin(): boolean {
  return isModuleMockEnabled('auth') === isModuleMockEnabled('order')
}
