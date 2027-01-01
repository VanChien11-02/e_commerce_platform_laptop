import { afterEach, expect, it, vi } from 'vitest'
import { configuredModules, isModuleMockEnabled } from './featureFlags'

afterEach(() => {
  vi.unstubAllEnvs()
})

it('dùng tài khoản thật khi thiếu VITE_REAL_MODULES', () => {
  expect(configuredModules(undefined)).toEqual(new Set(['auth', 'user']))
})

it.each(['', '   '])('chạy demo khi VITE_REAL_MODULES là "%s"', raw => {
  expect(configuredModules(raw)).toEqual(new Set())
})

it('chuẩn hóa tên module, loại tên trùng và bỏ qua tên lạ', () => {
  expect(configuredModules(' User, REVIEW ,ORDER,order,unknown ')).toEqual(
    new Set(['auth', 'user', 'order', 'review']),
  )
})

it('dùng tài khoản thật ngay cả khi chỉ cấu hình order', () => {
  expect(configuredModules('order')).toEqual(new Set(['auth', 'user', 'order']))
  vi.stubEnv('VITE_REAL_MODULES', 'order')
  vi.stubEnv('VITE_USE_MOCK', 'true')
  expect(isModuleMockEnabled('auth')).toBe(false)
  expect(isModuleMockEnabled('user')).toBe(false)
  expect(isModuleMockEnabled('order')).toBe(false)
  expect(isModuleMockEnabled('payment')).toBe(true)
})

it('ưu tiên cờ cũ VITE_USE_MOCK=false để bật mọi API kể cả khi danh sách rỗng', () => {
  expect(configuredModules('', 'false')).toEqual(new Set([
    'auth', 'user', 'catalog', 'cart', 'voucher', 'checkout', 'order', 'review', 'payment', 'inventory',
  ]))
})
