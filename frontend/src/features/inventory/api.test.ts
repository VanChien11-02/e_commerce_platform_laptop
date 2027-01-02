import { afterEach, describe, expect, it, vi } from 'vitest'
import { httpClient } from '../../shared/api/httpClient'
import { mockStore } from '../../shared/mock/mockStore'
import {
  fetchAdminInventory,
  fetchAdminMovements,
  fetchAdminSuppliers,
  importStockBatchAction,
  saveAdminSupplierAction,
  toImportStockBatchPayload,
  toSaveSupplierPayload,
  toggleAdminSupplierAction,
} from './api'

afterEach(() => {
  vi.unstubAllEnvs()
  vi.restoreAllMocks()
  mockStore.reset()
})

describe('inventory payload builders', () => {
  it('strips extra fields and normalizes supplier payload', () => {
    const dirty = {
      id: 99,
      code: '  ncc-asus  ',
      name: '  ASUS Việt Nam  ',
      phone: '   ',
      email: ' sales@asus.vn ',
      address: '',
      active: true,
    }
    const payload = toSaveSupplierPayload(dirty)
    expect(payload).toEqual({
      code: 'NCC-ASUS',
      name: 'ASUS Việt Nam',
      phone: null,
      email: 'sales@asus.vn',
      address: null,
      active: true,
    })
    expect('id' in payload).toBe(false)
  })

  it('normalizes import batch referenceCode and optional note', () => {
    const payload = toImportStockBatchPayload({
      supplierId: 2,
      referenceCode: '  lo-2026-10  ',
      lines: [{ variantId: 101, quantity: 3, unitCost: 14_500_000 }],
      note: '   ',
    })
    expect(payload).toEqual({
      supplierId: 2,
      referenceCode: 'LO-2026-10',
      lines: [{ variantId: 101, quantity: 3, unitCost: 14_500_000 }],
      note: null,
    })
  })
})

describe('inventory real API mode', () => {
  it('calls read endpoints and omits empty movement filter params', async () => {
    vi.stubEnv('VITE_REAL_MODULES', 'inventory')
    const get = vi.spyOn(httpClient, 'get').mockResolvedValue({ data: [] } as never)

    await fetchAdminInventory()
    await fetchAdminSuppliers()
    await fetchAdminMovements({ variantId: 101, kind: undefined, referenceCode: '   ' })

    expect(get).toHaveBeenNthCalledWith(1, '/admin/inventory')
    expect(get).toHaveBeenNthCalledWith(2, '/admin/suppliers')
    expect(get).toHaveBeenNthCalledWith(3, '/admin/inventory/movements', {
      params: { variantId: 101 },
    })
  })

  it('sends { active } body when toggling supplier active status', async () => {
    vi.stubEnv('VITE_REAL_MODULES', 'inventory')
    const patch = vi.spyOn(httpClient, 'patch').mockResolvedValue({
      data: { id: 5, code: 'NCC-DIGI', name: 'Digiworld', phone: null, email: null, address: null, active: false },
    } as never)

    await toggleAdminSupplierAction(1, 5, false)

    expect(patch).toHaveBeenCalledWith('/admin/suppliers/5/active', { active: false })
  })

  it('sends whitelisted payload on PUT supplier without id', async () => {
    vi.stubEnv('VITE_REAL_MODULES', 'inventory')
    const put = vi.spyOn(httpClient, 'put').mockResolvedValue({
      data: { id: 5, code: 'NCC-DIGI', name: 'Digi', phone: '0901', email: null, address: 'HCM', active: true },
    } as never)

    await saveAdminSupplierAction(1, {
      id: 5,
      code: 'ncc-digi',
      name: 'Digi',
      phone: '0901',
      email: '',
      address: 'HCM',
      active: true,
    })

    expect(put).toHaveBeenCalledWith('/admin/suppliers/5', {
      code: 'NCC-DIGI',
      name: 'Digi',
      phone: '0901',
      email: null,
      address: 'HCM',
      active: true,
    })
  })

  it('returns ImportStockBatchResponse including replayed flag', async () => {
    vi.stubEnv('VITE_REAL_MODULES', 'inventory')
    const serverResponse = {
      referenceCode: 'LO-2026-09',
      supplierId: 2,
      replayed: true,
      movements: [],
    }
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: serverResponse } as never)

    const result = await importStockBatchAction(1, {
      supplierId: 2,
      referenceCode: 'lo-2026-09',
      lines: [{ variantId: 101, quantity: 2, unitCost: 13_500_000 }],
      note: 'ok',
    })

    expect(post).toHaveBeenCalledWith('/admin/inventory/imports', {
      supplierId: 2,
      referenceCode: 'LO-2026-09',
      lines: [{ variantId: 101, quantity: 2, unitCost: 13_500_000 }],
      note: 'ok',
    })
    expect(result).toEqual(serverResponse)
    expect(result.replayed).toBe(true)
  })
})

describe('inventory mock mode contract', () => {
  it('maps mock import response and supplier fields to the backend DTO shape', async () => {
    vi.stubEnv('VITE_USE_MOCK', 'true')
    vi.stubEnv('VITE_REAL_MODULES', '')
    const admin = mockStore.getState().users.find(u => u.role === 'ADMIN')!
    const suppliers = await fetchAdminSuppliers()
    expect(suppliers.length).toBeGreaterThan(0)
    expect('phone' in suppliers[0]).toBe(true)
    expect('email' in suppliers[0]).toBe(true)
    expect('address' in suppliers[0]).toBe(true)

    const inv = await fetchAdminInventory()
    expect(inv.length).toBeGreaterThan(0)
    expect(typeof inv[0].productName).toBe('string')
    expect(typeof inv[0].configuration).toBe('string')

    const res = await importStockBatchAction(admin.id, {
      supplierId: suppliers.find(s => s.active)!.id,
      referenceCode: 'LO-TEST-MOCK',
      lines: [{ variantId: inv[0].variantId, quantity: 1, unitCost: 12_000_000 }],
      note: 'mock import',
    })
    expect(res.replayed).toBe(false)
    expect(res.referenceCode).toBe('LO-TEST-MOCK')
    expect(res.movements.length).toBe(1)
  })
})
