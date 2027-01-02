import { afterEach, expect, it, vi } from 'vitest'
import { configuredModules } from '../api/featureFlags'
import { adminPageEnabled, canOpen } from './moduleAccess'

afterEach(() => vi.unstubAllEnvs())

it('chỉ mở quản lý người dùng theo cấu hình mặc định', () => {
  const modules = configuredModules(undefined)
  expect(canOpen('users', modules)).toBe(true)
  expect(canOpen('orders', modules)).toBe(false)
  expect(canOpen('orderReview', modules)).toBe(false)
})

it('tách quyền vào đơn và đánh giá theo dòng đơn', () => {
  const orders = configuredModules('auth,user,order')
  expect(canOpen('orders', orders)).toBe(true)
  expect(canOpen('orderReview', orders)).toBe(false)
  expect(canOpen('orderReview', configuredModules('review'))).toBe(false)
  expect(canOpen('orderReview', configuredModules('order,review'))).toBe(true)
})

it.each(['auth', 'user'])('từ chối tập module thiếu %s', missing => {
  const modules = configuredModules('order,review')
  modules.delete(missing)
  expect(canOpen('users', modules)).toBe(false)
  expect(canOpen('orders', modules)).toBe(false)
  expect(canOpen('orderReview', modules)).toBe(false)
})

it('chỉ mở sản phẩm, tồn kho và nhà cung cấp khi bật đồng thời catalog và inventory', () => {
  expect(canOpen('productsAdmin', configuredModules('catalog'))).toBe(false)
  expect(canOpen('inventory', configuredModules('catalog'))).toBe(false)
  expect(canOpen('productsAdmin', configuredModules('inventory'))).toBe(false)
  expect(canOpen('inventory', configuredModules('inventory'))).toBe(false)
  const both = configuredModules('catalog,inventory')
  expect(canOpen('productsAdmin', both)).toBe(true)
  expect(canOpen('inventory', both)).toBe(true)
})

it.each([
  'productReviews', 'dashboard',
] as const)('chỉ mở %s ở demo kể cả khi bật mọi API thật', feature => {
  expect(canOpen(feature, configuredModules(''))).toBe(true)
  expect(canOpen(feature, configuredModules('', 'false'))).toBe(false)
})

it('opens implemented TV2 and payment APIs through the shared menu/route policy', () => {
  const all=configuredModules('auth,user,cart,voucher,checkout,order,payment')
  for(const feature of ['cart','voucher','checkout','payment'] as const) expect(canOpen(feature,all)).toBe(true)
  expect(canOpen('cart',configuredModules('cart'))).toBe(true)
  expect(canOpen('voucher',configuredModules('voucher'))).toBe(true)
  expect(canOpen('payment',configuredModules('payment'))).toBe(false)
  expect(canOpen('payment',configuredModules('order,payment'))).toBe(true)
  for(const missing of ['cart','voucher','checkout','order']){
    const incomplete=new Set(all);incomplete.delete(missing);expect(canOpen('checkout',incomplete)).toBe(false)
  }
})

it('không cho phép URL quản trị ngoài danh sách ngay cả ở demo', () => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', '')
  expect(adminPageEnabled('/admin')).toBe(true)
  expect(adminPageEnabled('/admin/unknown')).toBe(false)
})
