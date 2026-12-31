import { isModuleMockEnabled } from '../../shared/api/featureFlags'

// Hai nguồn phải cùng demo hoặc cùng thật; không dùng phiên thật để đọc voucher mẫu.
export function canOpenVoucherAdmin(): boolean {
  return isModuleMockEnabled('auth') === isModuleMockEnabled('voucher')
}
