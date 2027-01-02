import { afterEach, expect, it, vi } from 'vitest'
import { isValidElement } from 'react'
import { matchRoutes, Navigate, MemoryRouter } from 'react-router-dom'
import { renderToStaticMarkup } from 'react-dom/server'
import { canOpenVoucherAdmin } from './adminVoucherAccess'

afterEach(() => vi.unstubAllEnvs())

it.each([
  ['', true], ['auth,user', false], ['voucher', true], ['auth,user,voucher', true],
  ['auth,voucher', true], ['user,voucher', true], ['auth,user,order', false],
])('gates voucher admin in configuration %s', (modules, expected) => {
  vi.stubEnv('VITE_USE_MOCK', 'true')
  vi.stubEnv('VITE_REAL_MODULES', modules)
  expect(canOpenVoucherAdmin()).toBe(expected)
})

it('opens the real voucher URL while keeping other mock admin pages blocked', async () => {
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,voucher')
  vi.resetModules()
  const { routes } = await import('../../app/routes')
  const voucher = matchRoutes(routes, '/admin/vouchers')?.at(-1)?.route.element
  const inventory = matchRoutes(routes, '/admin/inventory')?.at(-1)?.route.element
  expect(isValidElement(voucher) && voucher.type).not.toBe(Navigate)
  expect(renderToStaticMarkup(<MemoryRouter>{inventory}</MemoryRouter>)).toContain('Chức năng chưa khả dụng')
}, 15000)
