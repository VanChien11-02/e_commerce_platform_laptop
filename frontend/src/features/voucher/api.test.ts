import { afterEach, expect, it, vi } from 'vitest'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import * as api from './api'

afterEach(() => { vi.unstubAllEnvs(); vi.restoreAllMocks() })

const payload = {
  code: 'LAP300', discountType: 'FIXED' as const, discountValue: 300000,
  maxDiscount: null, minOrderSubtotal: 15000000, usageLimit: 50, usageLimitPerUser: 2,
  startsAt: '2026-12-31T01:00:00Z', endsAt: '2027-01-31T13:30:00Z', active: true,
}

it('sends only writable fields when creating and editing a real voucher', async () => {
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,voucher')
  const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: { id: 42, ...payload, usageCount: 0 } } as never)
  const put = vi.spyOn(httpClient, 'put').mockResolvedValue({ data: { id: 42, ...payload, usageCount: 0 } } as never)
  await api.saveAdminVoucher(3, { ...payload, id: undefined })
  const edited = { ...payload, id: 42, title: 'Không phải cột DB', adminId: 999 }
  await api.saveAdminVoucher(3, edited)
  expect(post).toHaveBeenCalledWith('/admin/vouchers', payload)
  expect(put).toHaveBeenCalledWith('/admin/vouchers/42', payload)
})

it('lists persisted vouchers and sets active explicitly instead of toggling', async () => {
  vi.stubEnv('VITE_REAL_MODULES', 'auth,user,voucher')
  vi.spyOn(httpClient, 'get').mockResolvedValue({ data: [{ id: 42, ...payload, usageCount: 2 }] } as never)
  const patch = vi.spyOn(httpClient, 'patch').mockResolvedValue({ data: { id: 42, ...payload, active: false, usageCount: 2 } } as never)
  const vouchers = await api.listAdminVouchers()
  expect(vouchers[0]).toMatchObject({ id: 42, usageCount: 2 })
  await api.setAdminVoucherActive(3, 42, false)
  await api.setAdminVoucherActive(3, 42, false)
  expect(patch).toHaveBeenNthCalledWith(1, '/admin/vouchers/42/active', { active: false })
  expect(patch).toHaveBeenNthCalledWith(2, '/admin/vouchers/42/active', { active: false })
})

it('keeps demo writes and repeated set-active consistent with the real contract', async () => {
  vi.stubEnv('VITE_REAL_MODULES', '')
  vi.stubEnv('VITE_USE_MOCK', 'true')
  mockStore.reset()
  const created = await api.saveAdminVoucher(3, { ...payload, code: 'TEST_ADMIN' })
  expect((await api.listAdminVouchers()).find(v => v.id === created.id)?.code).toBe('TEST_ADMIN')
  await api.setAdminVoucherActive(3, created.id, false)
  await api.setAdminVoucherActive(3, created.id, false)
  expect((await api.listAdminVouchers()).find(v => v.id === created.id)?.active).toBe(false)
  await expect(api.setAdminVoucherActive(1, created.id, false)).rejects.toThrow()
  await expect(api.saveAdminVoucher(3, { ...payload, code: 'TEST_ADMIN' })).rejects.toMatchObject({
    code: 'VOUCHER_CODE_EXISTS', fieldErrors: { code: expect.any(String) },
  })
})
